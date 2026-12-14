-- API tokens + read RPCs for the agent/MCP integration (2026-12-13).
--
-- Purpose: let an external agent read a user's OWN training data through the
-- `training-mcp` Edge Function, authenticating with a personal API token
-- instead of a Supabase JWT.
--
-- Security model:
--  - A token is shown to the user exactly once (create_api_token). Only its
--    SHA-256 hash is stored, so a DB dump never yields a usable token.
--  - Tokens are generated server-side from pg_strong_random (gen_random_uuid),
--    like create_share (B2) — no dependency on the pgcrypto extension schema
--    under `search_path = ''`. Hashing uses the core pg_catalog.sha256().
--  - The Edge Function holds ONLY the anon key. Every read goes through a
--    SECURITY DEFINER `api_*` function that takes the raw token, resolves and
--    touches it (`_api_touch`), and returns that user's rows scoped by the
--    resolved user_id. The service_role key is never used, so a bug in the
--    function cannot read another user's data — the DB enforces the scope.
--  - api_tokens has RLS enabled with no policy and all table grants revoked:
--    direct PostgREST access (which would leak token_hash) returns nothing.
--    Management goes through the SECURITY DEFINER create/revoke/list RPCs,
--    which are owned by the migration role and bound to auth.uid().

create table if not exists public.api_tokens (
  id            uuid primary key default gen_random_uuid(),
  user_id       uuid not null references auth.users(id) on delete cascade,
  name          text not null,
  token_hash    text not null unique,
  token_prefix  text not null,
  created_at    timestamptz not null default now(),
  last_used_at  timestamptz,
  revoked_at    timestamptz,
  expires_at    timestamptz
);

comment on table public.api_tokens is
  'Personal API tokens for the agent/MCP integration. Only the SHA-256 hash is stored.';

-- Partial index: resolution and per-user listing both filter on live tokens.
create index if not exists api_tokens_active_user_idx
  on public.api_tokens (user_id) where revoked_at is null;

alter table public.api_tokens enable row level security;
revoke all on table public.api_tokens from anon, authenticated;

-- ---------------------------------------------------------------------------
-- Token generation + hashing helpers
-- ---------------------------------------------------------------------------

-- 256 bits from two gen_random_uuid() calls (pg_strong_random), url-safe
-- base64, no padding, with an `spk_` prefix so the token is self-identifying.
create or replace function public._api_new_token()
returns text
language sql
volatile
security definer
set search_path = ''
as $$
  select 'spk_' || pg_catalog.replace(
    pg_catalog.replace(
      pg_catalog.replace(
        pg_catalog.encode(
          pg_catalog.uuid_send(pg_catalog.gen_random_uuid())
            || pg_catalog.uuid_send(pg_catalog.gen_random_uuid()),
          'base64'),
        '+', '-'),
      '/', '_'),
    '=', '');
$$;

create or replace function public._api_hash(p_token text)
returns text
language sql
immutable
security definer
set search_path = ''
as $$
  select pg_catalog.encode(pg_catalog.sha256(pg_catalog.convert_to(p_token, 'UTF8')), 'hex');
$$;

-- Resolves a raw token to its owner and stamps last_used_at. Returns NULL when
-- the token is unknown, revoked or expired. Owner-run (DEFINER) so the `api_*`
-- read functions can call it even though anon/authenticated can't execute it.
create or replace function public._api_touch(p_token text)
returns uuid
language plpgsql
volatile
security definer
set search_path = ''
as $$
declare
  v_uid uuid;
begin
  update public.api_tokens
     set last_used_at = now()
   where token_hash = public._api_hash(p_token)
     and revoked_at is null
     and (expires_at is null or expires_at > now())
  returning user_id into v_uid;
  return v_uid;
end;
$$;

revoke all on function public._api_new_token() from public, anon, authenticated;
revoke all on function public._api_hash(text) from public, anon, authenticated;
revoke all on function public._api_touch(text) from public, anon, authenticated;

-- ---------------------------------------------------------------------------
-- Management RPCs (called by the Android app with the user's JWT)
-- ---------------------------------------------------------------------------

-- Creates a token and returns the plaintext EXACTLY ONCE. Store it now.
create or replace function public.create_api_token(p_name text)
returns jsonb
language plpgsql
volatile
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_name text;
  v_token text;
  v_id uuid;
begin
  if v_uid is null or coalesce((auth.jwt() ->> 'is_anonymous')::boolean, false) then
    raise exception 'not_authenticated' using errcode = '42501';
  end if;
  v_name := left(btrim(coalesce(p_name, '')), 60);
  if v_name = '' then
    raise exception 'name_required' using errcode = '22023';
  end if;
  if (select count(*) from public.api_tokens where user_id = v_uid and revoked_at is null) >= 20 then
    raise exception 'too_many_tokens' using errcode = '22023';
  end if;

  v_token := public._api_new_token();
  insert into public.api_tokens (user_id, name, token_hash, token_prefix)
  values (v_uid, v_name, public._api_hash(v_token), left(v_token, 12))
  returning id into v_id;

  return jsonb_build_object('id', v_id, 'name', v_name, 'token', v_token, 'prefix', left(v_token, 12));
end;
$$;

-- Lists the caller's tokens WITHOUT the hash or plaintext.
create or replace function public.list_api_tokens()
returns jsonb
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
begin
  if v_uid is null or coalesce((auth.jwt() ->> 'is_anonymous')::boolean, false) then
    raise exception 'not_authenticated' using errcode = '42501';
  end if;
  return (
    select coalesce(jsonb_agg(
      jsonb_build_object(
        'id', t.id,
        'name', t.name,
        'prefix', t.token_prefix,
        'created_at', t.created_at,
        'last_used_at', t.last_used_at,
        'revoked_at', t.revoked_at,
        'expires_at', t.expires_at
      ) order by t.created_at desc), '[]'::jsonb)
    from public.api_tokens t
    where t.user_id = v_uid
  );
end;
$$;

-- Revokes one of the caller's tokens. Raises P0002 when it isn't theirs.
create or replace function public.revoke_api_token(p_id uuid)
returns void
language plpgsql
volatile
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_rows int;
begin
  if v_uid is null or coalesce((auth.jwt() ->> 'is_anonymous')::boolean, false) then
    raise exception 'not_authenticated' using errcode = '42501';
  end if;
  update public.api_tokens
     set revoked_at = now()
   where id = p_id and user_id = v_uid and revoked_at is null;
  get diagnostics v_rows = row_count;
  if v_rows = 0 then
    raise exception 'token_not_found' using errcode = 'P0002';
  end if;
end;
$$;

revoke all on function public.create_api_token(text) from public, anon;
revoke all on function public.list_api_tokens() from public, anon;
revoke all on function public.revoke_api_token(uuid) from public, anon;
grant execute on function public.create_api_token(text) to authenticated;
grant execute on function public.list_api_tokens() to authenticated;
grant execute on function public.revoke_api_token(uuid) to authenticated;

-- ---------------------------------------------------------------------------
-- Read RPCs (called by the training-mcp Edge Function with the anon key).
-- Each takes the raw token, scopes every row by the resolved user, and raises
-- 42501 'invalid_token' when the token is unknown/revoked/expired.
-- ---------------------------------------------------------------------------

-- Recent completed sessions with summary aggregates (no per-set detail).
create or replace function public.api_recent_workouts(
  p_token text,
  p_limit int default 20,
  p_before timestamptz default null
)
returns jsonb
language plpgsql
volatile
security definer
set search_path = ''
as $$
declare
  v_uid uuid := public._api_touch(p_token);
  v_limit int := least(greatest(coalesce(p_limit, 20), 1), 100);
begin
  if v_uid is null then
    raise exception 'invalid_token' using errcode = '42501';
  end if;
  return (
    select coalesce(jsonb_agg(j order by started_at desc), '[]'::jsonb)
    from (
      select
        s.started_at,
        jsonb_build_object(
          'session_id', s.id,
          'started_at', s.started_at,
          'completed_at', s.completed_at,
          'routine_name', r.name,
          'notes', s.notes,
          'total_sets', (
            select count(*) from public.workout_sets ws
            where ws.session_id = s.id and ws.is_warmup = false),
          'total_volume_kg', (
            select coalesce(sum(ws.weight_kg * ws.reps), 0) from public.workout_sets ws
            where ws.session_id = s.id and ws.is_warmup = false),
          'exercise_count', (
            select count(distinct ws.exercise_id) from public.workout_sets ws
            where ws.session_id = s.id)
        ) as j
      from public.workout_sessions s
      left join public.routines r on r.id = s.routine_id
      where s.user_id = v_uid
        and s.status = 'completed'
        and (p_before is null or s.started_at < p_before)
      order by s.started_at desc
      limit v_limit
    ) q
  );
end;
$$;

-- One session with its sets grouped by exercise, plus per-exercise notes.
create or replace function public.api_workout_detail(p_token text, p_session_id uuid)
returns jsonb
language plpgsql
volatile
security definer
set search_path = ''
as $$
declare
  v_uid uuid := public._api_touch(p_token);
  v_session public.workout_sessions;
begin
  if v_uid is null then
    raise exception 'invalid_token' using errcode = '42501';
  end if;
  select * into v_session
  from public.workout_sessions s
  where s.id = p_session_id and s.user_id = v_uid;
  if not found then
    return 'null'::jsonb;
  end if;

  return jsonb_build_object(
    'session_id', v_session.id,
    'started_at', v_session.started_at,
    'completed_at', v_session.completed_at,
    'status', v_session.status,
    'notes', v_session.notes,
    'routine_name', (select r.name from public.routines r where r.id = v_session.routine_id),
    'exercises', coalesce((
      select jsonb_agg(ex order by ex_name)
      from (
        select
          e.name as ex_name,
          jsonb_build_object(
            'exercise_id', e.id,
            'exercise_name', e.name,
            'muscle_group', mg.name,
            'note', (
              select n.note from public.workout_exercise_notes n
              where n.session_id = v_session.id and n.exercise_id = e.id),
            'sets', (
              select coalesce(jsonb_agg(
                jsonb_build_object(
                  'set_number', ws.set_number,
                  'weight_kg', ws.weight_kg,
                  'reps', ws.reps,
                  'rpe', ws.rpe,
                  'is_warmup', ws.is_warmup,
                  'completed_at', ws.completed_at
                ) order by ws.set_number), '[]'::jsonb)
              from public.workout_sets ws
              where ws.session_id = v_session.id and ws.exercise_id = e.id)
          ) as ex
        from (select distinct exercise_id from public.workout_sets where session_id = v_session.id) d
        join public.exercises e on e.id = d.exercise_id
        left join public.muscle_groups mg on mg.id = e.muscle_group_id
      ) q
    ), '[]'::jsonb)
  );
end;
$$;

-- Recent non-warmup sets for one exercise across sessions (progression).
create or replace function public.api_exercise_history(
  p_token text,
  p_exercise_id int,
  p_limit int default 50
)
returns jsonb
language plpgsql
volatile
security definer
set search_path = ''
as $$
declare
  v_uid uuid := public._api_touch(p_token);
  v_limit int := least(greatest(coalesce(p_limit, 50), 1), 200);
begin
  if v_uid is null then
    raise exception 'invalid_token' using errcode = '42501';
  end if;
  return (
    select coalesce(jsonb_agg(j order by completed_at desc), '[]'::jsonb)
    from (
      select
        ws.completed_at,
        jsonb_build_object(
          'session_id', ws.session_id,
          'set_number', ws.set_number,
          'weight_kg', ws.weight_kg,
          'reps', ws.reps,
          'rpe', ws.rpe,
          'completed_at', ws.completed_at
        ) as j
      from public.workout_sets ws
      join public.workout_sessions s on s.id = ws.session_id
      where s.user_id = v_uid
        and s.status = 'completed'
        and ws.exercise_id = p_exercise_id
        and ws.is_warmup = false
      order by ws.completed_at desc
      limit v_limit
    ) q
  );
end;
$$;

-- All personal records with the exercise name and muscle group.
create or replace function public.api_personal_records(p_token text)
returns jsonb
language plpgsql
volatile
security definer
set search_path = ''
as $$
declare
  v_uid uuid := public._api_touch(p_token);
begin
  if v_uid is null then
    raise exception 'invalid_token' using errcode = '42501';
  end if;
  return (
    select coalesce(jsonb_agg(
      jsonb_build_object(
        'exercise_id', pr.exercise_id,
        'exercise_name', e.name,
        'muscle_group', mg.name,
        'best_weight_kg', pr.best_weight_kg,
        'best_reps_at_weight', pr.best_reps_at_weight,
        'estimated_1rm', pr.estimated_1rm,
        'achieved_at', pr.achieved_at
      ) order by pr.estimated_1rm desc), '[]'::jsonb)
    from public.personal_records pr
    join public.exercises e on e.id = pr.exercise_id
    left join public.muscle_groups mg on mg.id = e.muscle_group_id
    where pr.user_id = v_uid
  );
end;
$$;

-- The user's routines with days and planned exercises.
create or replace function public.api_routines(p_token text, p_include_archived boolean default false)
returns jsonb
language plpgsql
volatile
security definer
set search_path = ''
as $$
declare
  v_uid uuid := public._api_touch(p_token);
begin
  if v_uid is null then
    raise exception 'invalid_token' using errcode = '42501';
  end if;
  return (
    select coalesce(jsonb_agg(j order by updated_at desc), '[]'::jsonb)
    from (
      select
        r.updated_at,
        jsonb_build_object(
          'routine_id', r.id,
          'name', r.name,
          'description', r.description,
          'days_per_week', r.days_per_week,
          'is_archived', r.is_archived,
          'created_at', r.created_at,
          'updated_at', r.updated_at,
          'days', coalesce((
            select jsonb_agg(
              jsonb_build_object(
                'day_number', d.day_number,
                'name', d.name,
                'exercises', coalesce((
                  select jsonb_agg(
                    jsonb_build_object(
                      'exercise_id', re.exercise_id,
                      'exercise_name', e.name,
                      'muscle_group', mg.name,
                      'sort_order', re.sort_order,
                      'target_sets', re.target_sets,
                      'target_reps', re.target_reps,
                      'rest_seconds', re.rest_seconds
                    ) order by re.sort_order)
                  from public.routine_exercises re
                  join public.exercises e on e.id = re.exercise_id
                  left join public.muscle_groups mg on mg.id = e.muscle_group_id
                  where re.routine_id = r.id and re.day_number = d.day_number
                ), '[]'::jsonb)
              ) order by d.day_number)
            from public.routine_days d
            where d.routine_id = r.id
          ), '[]'::jsonb)
        ) as j
      from public.routines r
      where r.user_id = v_uid
        and (p_include_archived or r.is_archived = false)
    ) q
  );
end;
$$;

-- Profile and goal, plus a couple of lifetime counters for context.
create or replace function public.api_profile(p_token text)
returns jsonb
language plpgsql
volatile
security definer
set search_path = ''
as $$
declare
  v_uid uuid := public._api_touch(p_token);
begin
  if v_uid is null then
    raise exception 'invalid_token' using errcode = '42501';
  end if;
  return (
    select jsonb_build_object(
      'display_name', p.display_name,
      'fitness_goal', p.fitness_goal,
      'weight_kg', p.weight_kg,
      'height_cm', p.height_cm,
      'birth_date', p.birth_date,
      'created_at', p.created_at,
      'total_completed_sessions', (
        select count(*) from public.workout_sessions s
        where s.user_id = v_uid and s.status = 'completed'),
      'active_routines', (
        select count(*) from public.routines r
        where r.user_id = v_uid and r.is_archived = false)
    )
    from public.profiles p
    where p.id = v_uid
  );
end;
$$;

revoke all on function public.api_recent_workouts(text, int, timestamptz) from public;
revoke all on function public.api_workout_detail(text, uuid) from public;
revoke all on function public.api_exercise_history(text, int, int) from public;
revoke all on function public.api_personal_records(text) from public;
revoke all on function public.api_routines(text, boolean) from public;
revoke all on function public.api_profile(text) from public;

grant execute on function public.api_recent_workouts(text, int, timestamptz) to anon, authenticated;
grant execute on function public.api_workout_detail(text, uuid) to anon, authenticated;
grant execute on function public.api_exercise_history(text, int, int) to anon, authenticated;
grant execute on function public.api_personal_records(text) to anon, authenticated;
grant execute on function public.api_routines(text, boolean) to anon, authenticated;
grant execute on function public.api_profile(text) to anon, authenticated;

notify pgrst, 'reload schema';

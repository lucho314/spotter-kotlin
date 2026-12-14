-- Rolls back 20261213120000_api_tokens.sql: the agent/MCP read RPCs, the
-- management RPCs, the helpers and the api_tokens table (with every token).
-- Drop the training-mcp Edge Function separately (it just stops resolving).

drop function if exists public.api_profile(text);
drop function if exists public.api_routines(text, boolean);
drop function if exists public.api_personal_records(text);
drop function if exists public.api_exercise_history(text, int, int);
drop function if exists public.api_workout_detail(text, uuid);
drop function if exists public.api_recent_workouts(text, int, timestamptz);

drop function if exists public.revoke_api_token(uuid);
drop function if exists public.list_api_tokens();
drop function if exists public.create_api_token(text);

drop function if exists public._api_touch(text);
drop function if exists public._api_hash(text);
drop function if exists public._api_new_token();

drop table if exists public.api_tokens;

notify pgrst, 'reload schema';

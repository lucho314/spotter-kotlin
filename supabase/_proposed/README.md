# Backend Supabase: cambios aplicados y paso pendiente

El 2026-09-29 se aplicaron al proyecto `bqqpfldwzkfdvlvfjkbr` las cinco migraciones de
`migrations/`, en orden de nombre. Sus nombres en el historial remoto son `optimize_owner_rls`,
`b2_restrict_shared_routine_reads`, `b2_shared_routine_rpcs`,
`b1_create_routine_from_import_rpc` y `b6_ai_import_rate_limit`. La Edge Function
`parse-routine-image` se desplegó en versión 11 con `verify_jwt=true`. Los archivos permanecen
en `_proposed/` para conservar los enlaces existentes; representan la versión aplicada y no deben
desplegarse de nuevo por su cuenta.

`migrations_pending/b2_step2_drop_direct_shared_reads.sql` **no está aplicado**. Retira las
lecturas directas de shares y rutinas compartidas, que todavía usa la app React Native anterior.
Aplicarlo solo cuando ese cliente haya sido retirado y el cliente Kotlin use las RPC de sharing.
Mientras tanto, un usuario autenticado puede enumerar los shares activos; el rol anónimo ya no
puede leerlos.

`rollback/20260925_b1_b2_rollback.sql` es solo para una emergencia. Su parte A vuelve a abrir
la lectura anónima; no debe ejecutarse como paso normal. El estado previo y las verificaciones
posteriores están documentados en [`docs/query_index_review_2026-09-29.md`](../../docs/query_index_review_2026-09-29.md).

`migrations/20261001120000_workout_exercise_notes.sql` se aplicó a mano desde el SQL Editor el
2026-10-01. Crea la tabla de notas por ejercicio que usa el entrenamiento. Su rollback es
`rollback/20261001_workout_exercise_notes_rollback.sql`.

`migrations/20261022120000_revoke_trigger_function_execute.sql` **no está aplicado**. Quita el
permiso EXECUTE de `anon`, `authenticated` y `public` sobre las funciones de trigger
`handle_new_user()` y `update_personal_record()`, que hoy quedan expuestas como `/rest/v1/rpc`
(advisors 0028/0029). Los triggers siguen funcionando porque Postgres solo exige EXECUTE al crear
el trigger. Su rollback es `rollback/20261022_revoke_trigger_function_execute_rollback.sql`.

`migrations/20261213120000_api_tokens.sql` se aplicó al proyecto `bqqpfldwzkfdvlvfjkbr` el
2026-12-14, y la Edge Function `training-mcp` se desplegó el mismo día en versión 1 con
`verify_jwt=false` (ver `config.toml`), porque la autenticación es el token propio y no un JWT de
Supabase. Agrega la integración con agentes (MCP): la tabla `api_tokens` (solo guarda el hash
SHA-256 del token), las RPC de gestión `create_api_token`/`list_api_tokens`/`revoke_api_token` (las
llama la app con el JWT del usuario) y las RPC de lectura `api_*` (`SECURITY DEFINER`, reciben el
token en claro, lo resuelven con `_api_touch` y acotan las filas al `user_id` dueño). La Edge
Function consume esas RPC con la anon key —nunca con service_role— y expone el MCP sobre HTTP en
`https://bqqpfldwzkfdvlvfjkbr.supabase.co/functions/v1/training-mcp` (header
`Authorization: Bearer <token>`). Los archivos permanecen en `_proposed/`; representan la versión
aplicada y no deben desplegarse de nuevo por su cuenta. Su rollback es
`rollback/20261213_api_tokens_rollback.sql`. Un token de prueba se genera desde el SQL Editor con
la app en Perfil → Integraciones (usa el JWT del usuario), o desde el SQL Editor impersonando al
usuario en una sola transacción (el SQL Editor corre sin `auth.uid()`, así que
`select public.create_api_token('mi agente');` solo devuelve `not_authenticated`):

```sql
begin;
select set_config('request.jwt.claims',
  (select json_build_object('sub', id::text, 'role', 'authenticated')::text
     from auth.users where email = '<tu-email>' limit 1), true);
select public.create_api_token('mi agente');
commit;
```

El JSON de respuesta trae el `token` en claro una sola vez; en la base solo queda el hash.

Los advisors de seguridad marcan la tabla `api_tokens` con RLS sin policy y las funciones `api_*` /
`create_api_token`/`list_api_tokens`/`revoke_api_token` como `SECURITY DEFINER` ejecutables por
`anon`/`authenticated`: es intencional. `api_tokens` tiene RLS activa y todos los grants revocados,
así que PostgREST directo no devuelve nada; la autorización la hace el token (lecturas) o
`auth.uid()` (gestión), igual que el patrón ya existente `get_shared_routine`/`import_shared_routine`.

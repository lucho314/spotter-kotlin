import { assertEquals } from 'jsr:@std/assert@1'
import { asInt, isInvalidToken, parseBearer, TOOLS, toolList } from './mcp.ts'

// ---------------------------------------------------------------------------
// asInt
// ---------------------------------------------------------------------------
Deno.test('asInt: numeric string parsed', () => assertEquals(asInt('20', 10, 1, 100), 20))
Deno.test('asInt: number floored', () => assertEquals(asInt(20.9, 10, 1, 100), 20))
Deno.test('asInt: below min clamped', () => assertEquals(asInt(0, 20, 1, 100), 1))
Deno.test('asInt: above max clamped', () => assertEquals(asInt(1e9, 20, 1, 100), 100))
Deno.test('asInt: non-numeric returns fallback', () => assertEquals(asInt('abc', 20, 1, 100), 20))
Deno.test('asInt: null returns fallback', () => assertEquals(asInt(null, 50, 1, 200), 50))

// ---------------------------------------------------------------------------
// parseBearer
// ---------------------------------------------------------------------------
Deno.test('parseBearer: extracts token', () => assertEquals(parseBearer('Bearer spk_abc'), 'spk_abc'))
Deno.test('parseBearer: case-insensitive scheme', () => assertEquals(parseBearer('bearer spk_abc'), 'spk_abc'))
Deno.test('parseBearer: trims surrounding space', () => assertEquals(parseBearer('Bearer   spk_abc  '), 'spk_abc'))
Deno.test('parseBearer: missing header is null', () => assertEquals(parseBearer(null), null))
Deno.test('parseBearer: wrong scheme is null', () => assertEquals(parseBearer('Basic abc'), null))

// ---------------------------------------------------------------------------
// isInvalidToken
// ---------------------------------------------------------------------------
Deno.test('isInvalidToken: 42501 code', () => assertEquals(isInvalidToken({ code: '42501' }), true))
Deno.test('isInvalidToken: message match', () => assertEquals(isInvalidToken({ message: 'invalid_token' }), true))
Deno.test('isInvalidToken: other error false', () => assertEquals(isInvalidToken({ code: '23505' }), false))
Deno.test('isInvalidToken: null false', () => assertEquals(isInvalidToken(null), false))

// ---------------------------------------------------------------------------
// tool registry / buildParams
// ---------------------------------------------------------------------------
Deno.test('toolList: exposes all six tools with schemas', () => {
  const names = toolList().tools.map((t) => t.name).sort()
  assertEquals(names, [
    'get_exercise_history',
    'get_personal_records',
    'get_profile',
    'get_recent_workouts',
    'get_routines',
    'get_workout_detail',
  ])
})

Deno.test('get_recent_workouts: defaults limit and omits before', () => {
  assertEquals(TOOLS.get_recent_workouts.buildParams({}), { p_limit: 20, p_before: null })
})
Deno.test('get_recent_workouts: clamps limit and passes before', () => {
  assertEquals(
    TOOLS.get_recent_workouts.buildParams({ limit: 999, before: '2026-01-01T00:00:00Z' }),
    { p_limit: 100, p_before: '2026-01-01T00:00:00Z' },
  )
})
Deno.test('get_recent_workouts: blank before becomes null', () => {
  assertEquals(TOOLS.get_recent_workouts.buildParams({ before: '' }).p_before, null)
})
Deno.test('get_workout_detail: forwards session_id as string', () => {
  assertEquals(TOOLS.get_workout_detail.buildParams({ session_id: 'abc' }), { p_session_id: 'abc' })
})
Deno.test('get_exercise_history: builds id and default limit', () => {
  assertEquals(TOOLS.get_exercise_history.buildParams({ exercise_id: 42 }), { p_exercise_id: 42, p_limit: 50 })
})
Deno.test('get_routines: include_archived defaults false, coerces truthy', () => {
  assertEquals(TOOLS.get_routines.buildParams({}), { p_include_archived: false })
  assertEquals(TOOLS.get_routines.buildParams({ include_archived: true }), { p_include_archived: true })
  assertEquals(TOOLS.get_routines.buildParams({ include_archived: 'yes' }), { p_include_archived: false })
})
Deno.test('get_personal_records / get_profile: no params', () => {
  assertEquals(TOOLS.get_personal_records.buildParams({}), {})
  assertEquals(TOOLS.get_profile.buildParams({}), {})
})

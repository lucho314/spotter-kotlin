// Pure MCP helpers for the training-mcp function: the tool registry, argument
// coercion and small parsers. No Deno/HTTP/Supabase imports here so it can be
// unit-tested (see mcp_test.ts); index.ts wires these to the HTTP transport.

export const SERVER_NAME = 'spotter-training'
export const SERVER_VERSION = '1.0.0'
// Protocol version echoed back when the client doesn't send one.
export const DEFAULT_PROTOCOL_VERSION = '2025-06-18'

export type ToolArgs = Record<string, unknown>

export interface Tool {
  description: string
  inputSchema: Record<string, unknown>
  rpc: string
  buildParams: (args: ToolArgs) => Record<string, unknown>
}

/** Parses an integer argument, clamping to [min, max] and falling back when absent/invalid. */
export function asInt(v: unknown, fallback: number, min: number, max: number): number {
  const n = typeof v === 'number' ? Math.trunc(v) : Number.parseInt(String(v ?? ''), 10)
  if (!Number.isFinite(n)) return fallback
  return Math.min(Math.max(n, min), max)
}

export const TOOLS: Record<string, Tool> = {
  get_recent_workouts: {
    description:
      'Latest completed workout sessions (most recent first) with summary aggregates: date, routine, total sets, total volume (kg) and exercise count. Use get_workout_detail for per-set data.',
    inputSchema: {
      type: 'object',
      properties: {
        limit: { type: 'integer', minimum: 1, maximum: 100, description: 'How many sessions (default 20).' },
        before: { type: 'string', description: 'ISO-8601 timestamp; only sessions started before it (for paging).' },
      },
    },
    rpc: 'api_recent_workouts',
    buildParams: (a) => ({
      p_limit: asInt(a.limit, 20, 1, 100),
      p_before: typeof a.before === 'string' && a.before.length > 0 ? a.before : null,
    }),
  },
  get_workout_detail: {
    description:
      'Full detail of one workout session: every set grouped by exercise (weight, reps, RPE/RIR, warmup flag) plus per-exercise notes. Returns null if the session is not found.',
    inputSchema: {
      type: 'object',
      properties: { session_id: { type: 'string', description: 'The session UUID from get_recent_workouts.' } },
      required: ['session_id'],
    },
    rpc: 'api_workout_detail',
    buildParams: (a) => ({ p_session_id: String(a.session_id ?? '') }),
  },
  get_exercise_history: {
    description:
      'Recent working (non-warmup) sets for one exercise across all sessions, most recent first — the progression over time for that movement.',
    inputSchema: {
      type: 'object',
      properties: {
        exercise_id: { type: 'integer', description: 'The exercise id (from a workout detail or routine).' },
        limit: { type: 'integer', minimum: 1, maximum: 200, description: 'How many sets (default 50).' },
      },
      required: ['exercise_id'],
    },
    rpc: 'api_exercise_history',
    buildParams: (a) => ({ p_exercise_id: asInt(a.exercise_id, 0, 0, 2_000_000_000), p_limit: asInt(a.limit, 50, 1, 200) }),
  },
  get_personal_records: {
    description: "All of the user's personal records (best weight, best reps at that weight and estimated 1RM) per exercise.",
    inputSchema: { type: 'object', properties: {} },
    rpc: 'api_personal_records',
    buildParams: () => ({}),
  },
  get_routines: {
    description:
      "The user's routines (training plans) with their days and the planned exercises (target sets, reps, rest) — what was planned, to compare against what was done.",
    inputSchema: {
      type: 'object',
      properties: { include_archived: { type: 'boolean', description: 'Include archived routines (default false).' } },
    },
    rpc: 'api_routines',
    buildParams: (a) => ({ p_include_archived: a.include_archived === true }),
  },
  get_profile: {
    description:
      "The user's profile: display name, fitness goal, body metrics, and lifetime counts of completed sessions and active routines.",
    inputSchema: { type: 'object', properties: {} },
    rpc: 'api_profile',
    buildParams: () => ({}),
  },
}

export function toolList(): { tools: Array<Record<string, unknown>> } {
  return {
    tools: Object.entries(TOOLS).map(([name, t]) => ({
      name,
      description: t.description,
      inputSchema: t.inputSchema,
    })),
  }
}

/** A Postgres error that means the token was unknown, revoked or expired. */
export function isInvalidToken(error: { code?: string; message?: string } | null): boolean {
  if (!error) return false
  return error.code === '42501' || (error.message ?? '').includes('invalid_token')
}

/** Extracts the raw token from an `Authorization: Bearer <token>` header value. */
export function parseBearer(headerValue: string | null): string | null {
  const match = (headerValue ?? '').match(/^Bearer\s+(.+)$/i)
  return match ? match[1].trim() : null
}

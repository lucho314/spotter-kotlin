// training-mcp — a Model Context Protocol server (streamable HTTP, stateless)
// that lets an external agent read the CALLER's own training data.
//
// Security model:
//  - Deployed with verify_jwt = false (supabase/_proposed/config.toml): the caller
//    authenticates with a personal API token (`spk_...`), NOT a Supabase JWT, so the
//    platform JWT gate must be off. The token is validated in SQL, never here.
//  - The function holds ONLY the anon key. Every read goes through a SECURITY DEFINER
//    `api_*` RPC that takes the raw token and scopes rows by the resolved user_id
//    (see migration 20261213120000_api_tokens.sql). The service_role key is never used.
//  - The token is read from the Authorization header and forwarded to the RPC as an
//    argument; it is never logged and never placed in a URL.
//
// Transport: one HTTP POST per JSON-RPC message; the response is a single JSON object
// (stateless — no session id, no SSE). Handles initialize, tools/list, tools/call, ping
// and client notifications. Compatible with MCP streamable-HTTP clients that accept
// `application/json` responses.

import { createClient, type SupabaseClient } from 'npm:@supabase/supabase-js@2.116.0'
import {
  DEFAULT_PROTOCOL_VERSION,
  isInvalidToken,
  parseBearer,
  SERVER_NAME,
  SERVER_VERSION,
  type ToolArgs,
  TOOLS,
  toolList,
} from './mcp.ts'

const corsHeaders = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Headers':
    'authorization, x-client-info, apikey, content-type, mcp-protocol-version, mcp-session-id',
  'Access-Control-Allow-Methods': 'POST, OPTIONS',
}

// Never log the token, arguments or raw DB bodies.
function log(stage: string, details: Record<string, unknown> = {}): void {
  console.error(JSON.stringify({ fn: 'training-mcp', stage, ...details }))
}

function httpJson(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...corsHeaders, 'Content-Type': 'application/json' },
  })
}

type JsonRpcId = string | number | null
function rpcResult(id: JsonRpcId, result: unknown): Response {
  return httpJson({ jsonrpc: '2.0', id, result })
}
function rpcError(id: JsonRpcId, code: number, message: string, status = 200): Response {
  return httpJson({ jsonrpc: '2.0', id, error: { code, message } }, status)
}

async function callTool(
  supabase: SupabaseClient,
  token: string,
  name: string,
  args: ToolArgs,
): Promise<{ status: 'ok'; data: unknown } | { status: 'unauthorized' } | { status: 'tool_error'; message: string }> {
  const tool = TOOLS[name]
  if (!tool) return { status: 'tool_error', message: `Unknown tool: ${name}` }
  const params = { p_token: token, ...tool.buildParams(args) }
  const { data, error } = await supabase.rpc(tool.rpc, params)
  if (error) {
    if (isInvalidToken(error)) return { status: 'unauthorized' }
    log('rpc_error', { tool: name, code: error.code })
    return { status: 'tool_error', message: 'Could not read training data.' }
  }
  return { status: 'ok', data: data ?? null }
}

Deno.serve(async (req: Request): Promise<Response> => {
  if (req.method === 'OPTIONS') return new Response('ok', { headers: corsHeaders })
  if (req.method !== 'POST') return rpcError(null, -32600, 'Only POST is supported.', 405)

  const token = parseBearer(req.headers.get('authorization'))
  if (!token) {
    // No credentials at all: signal the client to authenticate.
    return httpJson({ jsonrpc: '2.0', id: null, error: { code: -32001, message: 'Missing API token.' } }, 401)
  }

  let message: { jsonrpc?: string; id?: JsonRpcId; method?: string; params?: Record<string, unknown> }
  try {
    message = await req.json()
  } catch {
    return rpcError(null, -32700, 'Parse error.', 400)
  }
  if (Array.isArray(message)) {
    // Batching is optional in MCP; this stateless server does not implement it.
    return rpcError(null, -32600, 'Batch requests are not supported.', 400)
  }

  const id: JsonRpcId = message.id ?? null
  const method = message.method ?? ''
  const params = message.params ?? {}

  // Notifications carry no id and expect no response body.
  if (method.startsWith('notifications/')) return new Response(null, { status: 202, headers: corsHeaders })

  if (method === 'initialize') {
    const requested = typeof params.protocolVersion === 'string' ? params.protocolVersion : DEFAULT_PROTOCOL_VERSION
    return rpcResult(id, {
      protocolVersion: requested,
      capabilities: { tools: { listChanged: false } },
      serverInfo: { name: SERVER_NAME, version: SERVER_VERSION },
    })
  }
  if (method === 'ping') return rpcResult(id, {})
  if (method === 'tools/list') return rpcResult(id, toolList())

  if (method === 'tools/call') {
    const name = typeof params.name === 'string' ? params.name : ''
    const args = (params.arguments ?? {}) as ToolArgs
    const supabaseUrl = Deno.env.get('SUPABASE_URL')
    const anonKey = Deno.env.get('SUPABASE_ANON_KEY')
    if (!supabaseUrl || !anonKey) {
      log('misconfigured', {})
      return rpcError(id, -32603, 'Server misconfigured.')
    }
    // A plain anon client: no incoming Authorization is forwarded, so RPCs run as `anon`.
    const supabase = createClient(supabaseUrl, anonKey, { auth: { persistSession: false } })

    const outcome = await callTool(supabase, token, name, args)
    if (outcome.status === 'unauthorized') {
      return httpJson({ jsonrpc: '2.0', id, error: { code: -32001, message: 'Invalid or revoked API token.' } }, 401)
    }
    if (outcome.status === 'tool_error') {
      return rpcResult(id, { content: [{ type: 'text', text: outcome.message }], isError: true })
    }
    return rpcResult(id, { content: [{ type: 'text', text: JSON.stringify(outcome.data) }] })
  }

  return rpcError(id, -32601, `Method not found: ${method}`)
})

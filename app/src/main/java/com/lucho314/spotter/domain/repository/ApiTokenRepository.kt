package com.lucho314.spotter.domain.repository

import com.lucho314.spotter.core.common.AppResult
import com.lucho314.spotter.domain.model.ApiToken
import com.lucho314.spotter.domain.model.CreatedApiToken

/**
 * Manages the user's personal API tokens for the agent/MCP integration. Backed by the
 * `create_api_token` / `list_api_tokens` / `revoke_api_token` SECURITY DEFINER RPCs, which scope
 * everything to the authenticated user; no `userId` is passed from the client.
 */
interface ApiTokenRepository {

    suspend fun list(): AppResult<List<ApiToken>>

    /** Creates a token; the returned [CreatedApiToken.token] is the only time the plaintext is available. */
    suspend fun create(name: String): AppResult<CreatedApiToken>

    suspend fun revoke(id: String): AppResult<Unit>
}

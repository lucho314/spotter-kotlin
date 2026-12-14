package com.lucho314.spotter.data.remote.datasource

import com.lucho314.spotter.data.remote.dto.ApiTokenDto
import com.lucho314.spotter.data.remote.dto.CreateApiTokenParams
import com.lucho314.spotter.data.remote.dto.CreatedApiTokenDto
import com.lucho314.spotter.data.remote.dto.RevokeApiTokenParams
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.rpc
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Calls the api-token RPCs. These are the first `postgrest.rpc(...)` uses in the app; every token
 * operation is a SECURITY DEFINER function bound to `auth.uid()`, so no `userId` is sent.
 * `list_api_tokens` returns a jsonb array and `create_api_token` a jsonb object, which PostgREST
 * returns verbatim as the response body.
 */
@Singleton
class SupabaseApiTokenRemoteDataSource @Inject constructor(
    private val postgrest: Postgrest,
) : ApiTokenRemoteDataSource {

    override suspend fun list(): List<ApiTokenDto> =
        postgrest.rpc("list_api_tokens").decodeList()

    override suspend fun create(name: String): CreatedApiTokenDto =
        postgrest.rpc("create_api_token", CreateApiTokenParams(name)).decodeAs()

    override suspend fun revoke(id: String) {
        postgrest.rpc("revoke_api_token", RevokeApiTokenParams(id))
    }
}

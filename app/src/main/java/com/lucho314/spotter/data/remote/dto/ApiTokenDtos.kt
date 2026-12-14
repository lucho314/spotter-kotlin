package com.lucho314.spotter.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Parameters for the `create_api_token(p_name)` RPC. Field names must match the SQL arguments. */
@Serializable
data class CreateApiTokenParams(@SerialName("p_name") val name: String)

/** Parameters for the `revoke_api_token(p_id)` RPC. */
@Serializable
data class RevokeApiTokenParams(@SerialName("p_id") val id: String)

/** Result of `create_api_token`: the plaintext [token] is present only here, right after creation. */
@Serializable
data class CreatedApiTokenDto(
    val id: String,
    val name: String,
    val token: String,
    val prefix: String,
)

/** One element of the `list_api_tokens` jsonb array (never includes the hash or plaintext). */
@Serializable
data class ApiTokenDto(
    val id: String,
    val name: String,
    val prefix: String,
    @SerialName("created_at") val createdAt: String,
    @SerialName("last_used_at") val lastUsedAt: String? = null,
    @SerialName("revoked_at") val revokedAt: String? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
)

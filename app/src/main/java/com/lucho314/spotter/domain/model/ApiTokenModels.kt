package com.lucho314.spotter.domain.model

import java.time.Instant

/**
 * A personal API token row as shown in the integrations screen. The plaintext token is never part
 * of this model - it only exists once, in [CreatedApiToken], right after creation.
 */
data class ApiToken(
    val id: String,
    val name: String,
    /** Short, non-secret leading slice of the token (e.g. `spk_AbC1`), to help the user tell them apart. */
    val prefix: String,
    val createdAt: Instant,
    val lastUsedAt: Instant?,
    val revoked: Boolean,
)

/** The result of creating a token: the plaintext [token] is returned exactly once and never stored. */
data class CreatedApiToken(
    val id: String,
    val name: String,
    val token: String,
    val prefix: String,
)

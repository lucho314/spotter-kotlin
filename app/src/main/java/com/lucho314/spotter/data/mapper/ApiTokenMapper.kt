package com.lucho314.spotter.data.mapper

import com.lucho314.spotter.data.remote.dto.ApiTokenDto
import com.lucho314.spotter.data.remote.dto.CreatedApiTokenDto
import com.lucho314.spotter.domain.model.ApiToken
import com.lucho314.spotter.domain.model.CreatedApiToken

fun ApiTokenDto.toDomain(): ApiToken = ApiToken(
    id = id,
    name = name,
    prefix = prefix,
    createdAt = createdAt.toInstant(),
    lastUsedAt = lastUsedAt?.toInstant(),
    revoked = revokedAt != null,
)

fun CreatedApiTokenDto.toDomain(): CreatedApiToken = CreatedApiToken(
    id = id,
    name = name,
    token = token,
    prefix = prefix,
)

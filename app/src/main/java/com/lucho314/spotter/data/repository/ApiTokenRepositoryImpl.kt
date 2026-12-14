package com.lucho314.spotter.data.repository

import com.lucho314.spotter.core.common.AppResult
import com.lucho314.spotter.core.common.map
import com.lucho314.spotter.core.network.safeCall
import com.lucho314.spotter.data.mapper.toDomain
import com.lucho314.spotter.data.remote.datasource.ApiTokenRemoteDataSource
import com.lucho314.spotter.domain.model.ApiToken
import com.lucho314.spotter.domain.model.CreatedApiToken
import com.lucho314.spotter.domain.repository.ApiTokenRepository
import javax.inject.Inject
import javax.inject.Singleton

/** Network-only, no local cache (ADR A3). */
@Singleton
class ApiTokenRepositoryImpl @Inject constructor(
    private val remote: ApiTokenRemoteDataSource,
) : ApiTokenRepository {

    override suspend fun list(): AppResult<List<ApiToken>> =
        safeCall { remote.list() }.map { dtos -> dtos.map { it.toDomain() } }

    override suspend fun create(name: String): AppResult<CreatedApiToken> =
        safeCall { remote.create(name) }.map { it.toDomain() }

    override suspend fun revoke(id: String): AppResult<Unit> =
        safeCall { remote.revoke(id) }
}

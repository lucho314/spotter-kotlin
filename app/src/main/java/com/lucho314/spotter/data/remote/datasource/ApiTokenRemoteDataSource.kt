package com.lucho314.spotter.data.remote.datasource

import com.lucho314.spotter.data.remote.dto.ApiTokenDto
import com.lucho314.spotter.data.remote.dto.CreatedApiTokenDto

interface ApiTokenRemoteDataSource {
    suspend fun list(): List<ApiTokenDto>
    suspend fun create(name: String): CreatedApiTokenDto
    suspend fun revoke(id: String)
}

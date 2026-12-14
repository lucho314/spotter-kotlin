package com.lucho314.spotter.testutil

import com.lucho314.spotter.data.remote.datasource.ApiTokenRemoteDataSource
import com.lucho314.spotter.data.remote.dto.ApiTokenDto
import com.lucho314.spotter.data.remote.dto.CreatedApiTokenDto

/** Throws plain exceptions (per ADR A2): the repository wraps every call with `safeCall`. */
class FakeApiTokenRemoteDataSource : ApiTokenRemoteDataSource {

    var tokens: List<ApiTokenDto> = emptyList()
    var created: CreatedApiTokenDto = CreatedApiTokenDto(id = "t1", name = "agent", token = "spk_plain", prefix = "spk_plain123")

    var listError: Throwable? = null
    var createError: Throwable? = null
    var revokeError: Throwable? = null

    val createCalls = mutableListOf<String>()
    val revokeCalls = mutableListOf<String>()

    override suspend fun list(): List<ApiTokenDto> {
        listError?.let { throw it }
        return tokens
    }

    override suspend fun create(name: String): CreatedApiTokenDto {
        createCalls += name
        createError?.let { throw it }
        return created
    }

    override suspend fun revoke(id: String) {
        revokeCalls += id
        revokeError?.let { throw it }
    }
}

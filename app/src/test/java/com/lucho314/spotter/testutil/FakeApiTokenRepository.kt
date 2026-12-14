package com.lucho314.spotter.testutil

import com.lucho314.spotter.core.common.AppError
import com.lucho314.spotter.core.common.AppResult
import com.lucho314.spotter.domain.model.ApiToken
import com.lucho314.spotter.domain.model.CreatedApiToken
import com.lucho314.spotter.domain.repository.ApiTokenRepository

class FakeApiTokenRepository : ApiTokenRepository {

    var listResult: AppResult<List<ApiToken>> = AppResult.Success(emptyList())
    var createResult: AppResult<CreatedApiToken> =
        AppResult.Success(CreatedApiToken(id = "t1", name = "agent", token = "spk_plain", prefix = "spk_plain123"))
    var revokeResult: AppResult<Unit> = AppResult.Success(Unit)

    val createCalls = mutableListOf<String>()
    val revokeCalls = mutableListOf<String>()
    var listCount = 0

    override suspend fun list(): AppResult<List<ApiToken>> {
        listCount++
        return listResult
    }

    override suspend fun create(name: String): AppResult<CreatedApiToken> {
        createCalls += name
        return createResult
    }

    override suspend fun revoke(id: String): AppResult<Unit> {
        revokeCalls += id
        return revokeResult
    }

    companion object {
        val notFound = AppResult.Failure(AppError.NotFound)
    }
}

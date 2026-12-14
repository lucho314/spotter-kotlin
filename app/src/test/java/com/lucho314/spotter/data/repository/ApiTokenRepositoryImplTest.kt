package com.lucho314.spotter.data.repository

import com.google.common.truth.Truth.assertThat
import com.lucho314.spotter.core.common.AppResult
import com.lucho314.spotter.data.remote.dto.ApiTokenDto
import com.lucho314.spotter.testutil.FakeApiTokenRemoteDataSource
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ApiTokenRepositoryImplTest {

    private lateinit var remote: FakeApiTokenRemoteDataSource
    private lateinit var repository: ApiTokenRepositoryImpl

    @Before
    fun setUp() {
        remote = FakeApiTokenRemoteDataSource()
        repository = ApiTokenRepositoryImpl(remote)
    }

    @Test
    fun `list maps dtos and parses timestamps and revoked flag`() = runTest {
        remote.tokens = listOf(
            ApiTokenDto(
                id = "t1",
                name = "agent",
                prefix = "spk_abc1",
                createdAt = "2026-12-01T10:00:00Z",
                lastUsedAt = "2026-12-05T12:30:00Z",
                revokedAt = null,
            ),
            ApiTokenDto(
                id = "t2",
                name = "old",
                prefix = "spk_def2",
                createdAt = "2026-11-01T10:00:00Z",
                lastUsedAt = null,
                revokedAt = "2026-12-02T09:00:00Z",
            ),
        )

        val result = repository.list()

        assertThat(result).isInstanceOf(AppResult.Success::class.java)
        val tokens = (result as AppResult.Success).value
        assertThat(tokens).hasSize(2)
        assertThat(tokens[0].createdAt).isEqualTo(Instant.parse("2026-12-01T10:00:00Z"))
        assertThat(tokens[0].lastUsedAt).isEqualTo(Instant.parse("2026-12-05T12:30:00Z"))
        assertThat(tokens[0].revoked).isFalse()
        assertThat(tokens[1].lastUsedAt).isNull()
        assertThat(tokens[1].revoked).isTrue()
    }

    @Test
    fun `create forwards the name and maps the plaintext token`() = runTest {
        remote.created = remote.created.copy(token = "spk_secret", prefix = "spk_secret1", name = "my agent")

        val result = repository.create("my agent")

        assertThat(remote.createCalls).containsExactly("my agent")
        assertThat((result as AppResult.Success).value.token).isEqualTo("spk_secret")
    }

    @Test
    fun `list failure is wrapped as AppResult Failure`() = runTest {
        remote.listError = RuntimeException("boom")

        val result = repository.list()

        assertThat(result).isInstanceOf(AppResult.Failure::class.java)
    }

    @Test
    fun `revoke forwards the id`() = runTest {
        repository.revoke("t1")

        assertThat(remote.revokeCalls).containsExactly("t1")
    }
}

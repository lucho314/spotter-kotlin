package com.lucho314.spotter.feature.apitokens

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.lucho314.spotter.R
import com.lucho314.spotter.core.common.AppResult
import com.lucho314.spotter.core.config.AppConfig
import com.lucho314.spotter.domain.model.ApiToken
import com.lucho314.spotter.testutil.FakeApiTokenRepository
import com.lucho314.spotter.testutil.MainDispatcherRule
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ApiTokensViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val config = AppConfig(
        supabaseUrl = "https://abc.supabase.co",
        supabaseAnonKey = "anon",
        googleWebClientId = null,
    )

    private fun viewModel(repository: FakeApiTokenRepository) = ApiTokensViewModel(repository, config)

    @Test
    fun `mcp url is derived from the supabase url`() = runTest {
        val vm = viewModel(FakeApiTokenRepository())
        runCurrent()

        assertThat(vm.uiState.value.mcpUrl).isEqualTo("https://abc.supabase.co/functions/v1/training-mcp")
    }

    @Test
    fun `load populates tokens`() = runTest {
        val repo = FakeApiTokenRepository()
        repo.listResult = AppResult.Success(
            listOf(ApiToken(id = "t1", name = "agent", prefix = "spk_a", createdAt = Instant.EPOCH, lastUsedAt = null, revoked = false)),
        )
        val vm = viewModel(repo)
        runCurrent()

        assertThat(vm.uiState.value.loading).isFalse()
        assertThat(vm.uiState.value.tokens).hasSize(1)
    }

    @Test
    fun `blank name shows error and does not call the repository`() = runTest {
        val repo = FakeApiTokenRepository()
        val vm = viewModel(repo)
        runCurrent()

        vm.onCreateClick()
        vm.onNameChange("   ")
        vm.onConfirmCreate()
        runCurrent()

        assertThat(vm.uiState.value.createErrorRes).isEqualTo(R.string.api_tokens_name_required)
        assertThat(repo.createCalls).isEmpty()
        assertThat(vm.uiState.value.nameDialogOpen).isTrue()
    }

    @Test
    fun `successful create exposes the plaintext token once and reloads`() = runTest {
        val repo = FakeApiTokenRepository()
        val vm = viewModel(repo)
        runCurrent()
        val reloadsBefore = repo.listCount

        vm.onCreateClick()
        vm.onNameChange("my agent")
        vm.onConfirmCreate()
        runCurrent()

        assertThat(repo.createCalls).containsExactly("my agent")
        assertThat(vm.uiState.value.createdToken?.token).isEqualTo("spk_plain")
        assertThat(vm.uiState.value.nameDialogOpen).isFalse()
        assertThat(repo.listCount).isEqualTo(reloadsBefore + 1)

        vm.onCreatedTokenDismiss()
        assertThat(vm.uiState.value.createdToken).isNull()
    }

    @Test
    fun `revoke confirm calls the repository, emits a message and reloads`() = runTest {
        val repo = FakeApiTokenRepository()
        val token = ApiToken(id = "t1", name = "agent", prefix = "spk_a", createdAt = Instant.EPOCH, lastUsedAt = null, revoked = false)
        val vm = viewModel(repo)
        runCurrent()

        vm.events.test {
            vm.onRevokeClick(token)
            assertThat(vm.uiState.value.revokeTarget).isEqualTo(token)
            vm.onRevokeConfirm()
            runCurrent()

            assertThat(repo.revokeCalls).containsExactly("t1")
            assertThat((awaitItem() as ApiTokensEvent.Message).messageRes).isEqualTo(R.string.api_tokens_revoked)
            cancelAndIgnoreRemainingEvents()
        }
    }
}

package com.lucho314.spotter.feature.apitokens

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lucho314.spotter.R
import com.lucho314.spotter.core.common.AppResult
import com.lucho314.spotter.core.config.AppConfig
import com.lucho314.spotter.domain.model.ApiToken
import com.lucho314.spotter.domain.model.CreatedApiToken
import com.lucho314.spotter.domain.repository.ApiTokenRepository
import com.lucho314.spotter.feature.common.toMessageRes
import com.lucho314.spotter.feature.common.toUserMessageRes
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ApiTokensUiState(
    val loading: Boolean = true,
    @StringRes val loadErrorRes: Int? = null,
    val tokens: List<ApiToken> = emptyList(),
    /** The MCP endpoint URL to paste into the agent. */
    val mcpUrl: String = "",
    // Create-token dialog.
    val nameDialogOpen: Boolean = false,
    val newName: String = "",
    val creating: Boolean = false,
    @StringRes val createErrorRes: Int? = null,
    /** Set right after a successful create: shown once so the user can copy the plaintext token. */
    val createdToken: CreatedApiToken? = null,
    // Revoke confirmation.
    val revokeTarget: ApiToken? = null,
    val revokingId: String? = null,
)

sealed interface ApiTokensEvent {
    data class Message(@StringRes val messageRes: Int) : ApiTokensEvent
}

@HiltViewModel
class ApiTokensViewModel @Inject constructor(
    private val repository: ApiTokenRepository,
    config: AppConfig,
) : ViewModel() {

    private val mcpUrl = "${config.supabaseUrl.trimEnd('/')}/functions/v1/training-mcp"

    private val _uiState = MutableStateFlow(ApiTokensUiState(mcpUrl = mcpUrl))
    val uiState: StateFlow<ApiTokensUiState> = _uiState.asStateFlow()

    private val eventChannel = Channel<ApiTokensEvent>(Channel.BUFFERED)
    val events: Flow<ApiTokensEvent> = eventChannel.receiveAsFlow()

    init {
        load()
    }

    fun retry() = load()

    private fun load() {
        _uiState.update { it.copy(loading = true, loadErrorRes = null) }
        viewModelScope.launch {
            when (val result = repository.list()) {
                is AppResult.Success -> _uiState.update { it.copy(loading = false, loadErrorRes = null, tokens = result.value) }
                is AppResult.Failure -> _uiState.update { it.copy(loading = false, loadErrorRes = result.error.toMessageRes()) }
            }
        }
    }

    fun onCreateClick() {
        _uiState.update { it.copy(nameDialogOpen = true, newName = "", createErrorRes = null) }
    }

    fun onNameChange(name: String) {
        _uiState.update { it.copy(newName = name, createErrorRes = null) }
    }

    fun onCreateDialogDismiss() {
        if (_uiState.value.creating) return
        _uiState.update { it.copy(nameDialogOpen = false, newName = "", createErrorRes = null) }
    }

    fun onConfirmCreate() {
        val state = _uiState.value
        if (state.creating) return
        val name = state.newName.trim()
        if (name.isEmpty()) {
            _uiState.update { it.copy(createErrorRes = R.string.api_tokens_name_required) }
            return
        }
        _uiState.update { it.copy(creating = true, createErrorRes = null) }
        viewModelScope.launch {
            when (val result = repository.create(name)) {
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(creating = false, nameDialogOpen = false, newName = "", createdToken = result.value)
                    }
                    load()
                }
                is AppResult.Failure -> _uiState.update { it.copy(creating = false, createErrorRes = result.error.toUserMessageRes()) }
            }
        }
    }

    fun onCreatedTokenDismiss() {
        _uiState.update { it.copy(createdToken = null) }
    }

    fun onRevokeClick(token: ApiToken) {
        _uiState.update { it.copy(revokeTarget = token) }
    }

    fun onRevokeDismiss() {
        _uiState.update { it.copy(revokeTarget = null) }
    }

    fun onRevokeConfirm() {
        val target = _uiState.value.revokeTarget ?: return
        _uiState.update { it.copy(revokeTarget = null, revokingId = target.id) }
        viewModelScope.launch {
            when (val result = repository.revoke(target.id)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(revokingId = null) }
                    eventChannel.send(ApiTokensEvent.Message(R.string.api_tokens_revoked))
                    load()
                }
                is AppResult.Failure -> {
                    _uiState.update { it.copy(revokingId = null) }
                    eventChannel.send(ApiTokensEvent.Message(result.error.toMessageRes()))
                }
            }
        }
    }

    fun onCopied() {
        viewModelScope.launch { eventChannel.send(ApiTokensEvent.Message(R.string.api_tokens_copied)) }
    }
}

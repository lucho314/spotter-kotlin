@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.lucho314.spotter.feature.apitokens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lucho314.spotter.R
import com.lucho314.spotter.core.designsystem.component.ConfirmDialog
import com.lucho314.spotter.core.designsystem.component.EmptyState
import com.lucho314.spotter.core.designsystem.component.ErrorState
import com.lucho314.spotter.core.designsystem.component.LoadingState
import com.lucho314.spotter.core.designsystem.component.SectionHeader
import com.lucho314.spotter.core.designsystem.component.SpotterButton
import com.lucho314.spotter.core.designsystem.component.SpotterButtonVariant
import com.lucho314.spotter.core.designsystem.component.SpotterCard
import com.lucho314.spotter.core.designsystem.component.SpotterTextField
import com.lucho314.spotter.core.designsystem.theme.Spacing
import com.lucho314.spotter.core.designsystem.theme.SpotterColors
import com.lucho314.spotter.domain.model.ApiToken
import com.lucho314.spotter.feature.common.ObserveAsEvents
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.launch

@Composable
fun ApiTokensScreen(
    onBack: () -> Unit,
    viewModel: ApiTokensViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    ObserveAsEvents(viewModel.events) { event ->
        when (event) {
            is ApiTokensEvent.Message -> scope.launch { snackbarHostState.showSnackbar(context.getString(event.messageRes)) }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.api_tokens_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.generic_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (!uiState.loading && uiState.loadErrorRes == null) {
                FloatingActionButton(onClick = viewModel::onCreateClick) {
                    Icon(Icons.Default.Add, contentDescription = stringResource(R.string.api_tokens_create))
                }
            }
        },
    ) { padding ->
        val loadErrorRes = uiState.loadErrorRes
        when {
            uiState.loading -> LoadingState(modifier = Modifier.padding(padding))
            loadErrorRes != null -> ErrorState(
                message = stringResource(loadErrorRes),
                onRetry = viewModel::retry,
                modifier = Modifier.padding(padding),
            )

            else -> ApiTokensContent(
                uiState = uiState,
                onRevokeClick = viewModel::onRevokeClick,
                onCopy = { text ->
                    clipboard.setText(AnnotatedString(text))
                    viewModel.onCopied()
                },
                modifier = Modifier.padding(padding),
            )
        }
    }

    if (uiState.nameDialogOpen) {
        CreateTokenDialog(
            name = uiState.newName,
            creating = uiState.creating,
            errorRes = uiState.createErrorRes,
            onNameChange = viewModel::onNameChange,
            onConfirm = viewModel::onConfirmCreate,
            onDismiss = viewModel::onCreateDialogDismiss,
        )
    }

    uiState.createdToken?.let { created ->
        CreatedTokenDialog(
            token = created.token,
            onCopy = {
                clipboard.setText(AnnotatedString(created.token))
                viewModel.onCopied()
            },
            onDismiss = viewModel::onCreatedTokenDismiss,
        )
    }

    uiState.revokeTarget?.let { target ->
        ConfirmDialog(
            title = stringResource(R.string.api_tokens_revoke_title),
            message = stringResource(R.string.api_tokens_revoke_message, target.name),
            onConfirm = viewModel::onRevokeConfirm,
            onDismiss = viewModel::onRevokeDismiss,
            confirmLabel = stringResource(R.string.api_tokens_revoke_confirm),
        )
    }
}

@Composable
private fun ApiTokensContent(
    uiState: ApiTokensUiState,
    onRevokeClick: (ApiToken) -> Unit,
    onCopy: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(Spacing.xl),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
    ) {
        item {
            Text(
                text = stringResource(R.string.api_tokens_description),
                style = MaterialTheme.typography.bodyMedium,
                color = SpotterColors.OnSurfaceVariant,
            )
        }

        item { SectionHeader(title = stringResource(R.string.api_tokens_endpoint_title)) }
        item {
            SpotterCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = uiState.mcpUrl,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = SpotterColors.OnSurface,
                )
                SpotterButton(
                    text = stringResource(R.string.api_tokens_copy_url),
                    onClick = { onCopy(uiState.mcpUrl) },
                    variant = SpotterButtonVariant.Ghost,
                    modifier = Modifier.fillMaxWidth().padding(top = Spacing.xs),
                )
            }
        }

        item { SectionHeader(title = stringResource(R.string.api_tokens_list_title)) }

        if (uiState.tokens.isEmpty()) {
            item {
                EmptyState(
                    title = stringResource(R.string.api_tokens_empty),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            items(uiState.tokens, key = { it.id }) { token ->
                TokenRow(
                    token = token,
                    revoking = uiState.revokingId == token.id,
                    onRevokeClick = { onRevokeClick(token) },
                )
            }
        }
    }
}

@Composable
private fun TokenRow(token: ApiToken, revoking: Boolean, onRevokeClick: () -> Unit) {
    SpotterCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                Text(text = token.name, style = MaterialTheme.typography.bodyLarge, color = SpotterColors.OnSurface)
                Text(
                    text = "${token.prefix}…",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = SpotterColors.OnSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.api_tokens_created_at, formatDate(token.createdAt)),
                    style = MaterialTheme.typography.bodySmall,
                    color = SpotterColors.OnSurfaceVariant,
                )
                Text(
                    text = token.lastUsedAt
                        ?.let { stringResource(R.string.api_tokens_last_used_at, formatDate(it)) }
                        ?: stringResource(R.string.api_tokens_never_used),
                    style = MaterialTheme.typography.bodySmall,
                    color = SpotterColors.OnSurfaceVariant,
                )
                if (token.revoked) {
                    Text(
                        text = stringResource(R.string.api_tokens_revoked_label),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            if (!token.revoked) {
                TextButton(onClick = onRevokeClick, enabled = !revoking) {
                    Text(stringResource(R.string.api_tokens_revoke_confirm), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun CreateTokenDialog(
    name: String,
    creating: Boolean,
    errorRes: Int?,
    onNameChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.api_tokens_create)) },
        text = {
            SpotterTextField(
                value = name,
                onValueChange = onNameChange,
                label = stringResource(R.string.api_tokens_name_label),
                enabled = !creating,
                isError = errorRes != null,
                supportingText = errorRes?.let { stringResource(it) },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = !creating) {
                Text(stringResource(R.string.api_tokens_create_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !creating) { Text(stringResource(R.string.generic_cancel)) }
        },
    )
}

@Composable
private fun CreatedTokenDialog(token: String, onCopy: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.api_tokens_created_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text(
                    text = stringResource(R.string.api_tokens_created_warning),
                    style = MaterialTheme.typography.bodyMedium,
                    color = SpotterColors.OnSurfaceVariant,
                )
                SpotterCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = token,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = SpotterColors.OnSurface,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onCopy) { Text(stringResource(R.string.api_tokens_copy_token)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.api_tokens_created_done)) }
        },
    )
}

private val dateFormatter: DateTimeFormatter =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withZone(ZoneId.systemDefault())

private fun formatDate(instant: Instant): String = dateFormatter.format(instant)

package com.prof18.feedflow.desktop.accounts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.prof18.feedflow.core.model.AccountConnectionUiState
import com.prof18.feedflow.core.model.AccountSyncUIState
import com.prof18.feedflow.core.utils.valueStartIn
import com.prof18.feedflow.desktop.settings.SettingsActionRow
import com.prof18.feedflow.desktop.settings.SettingsRow
import com.prof18.feedflow.desktop.settings.SettingsSection
import com.prof18.feedflow.desktop.testing.AccountE2eIds
import com.prof18.feedflow.desktop.ui.LocalFeedFlowStrings
import com.prof18.feedflow.desktop.ui.components.ConfirmationDialog
import com.prof18.feedflow.desktop.ui.components.FeedbackSuccessColor
import org.jetbrains.jewel.foundation.theme.JewelTheme
import org.jetbrains.jewel.ui.component.CircularProgressIndicator
import org.jetbrains.jewel.ui.component.Icon
import org.jetbrains.jewel.ui.component.Text

@Composable
internal fun AccountScreen(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    // The Accounts detail page draws the service header and back navigation.
    // Errors show inline: next to the connect form, or under the sync status once linked.
    Column(modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            content()
        }
    }
}

@Composable
internal fun CloudAccountContent(
    description: String,
    successMessage: String,
    noSyncMessage: String,
    disconnectMessage: String,
    uiState: AccountConnectionUiState,
    onBackupClick: (() -> Unit)?,
    onDisconnectClick: () -> Unit,
    modifier: Modifier = Modifier,
    lastUploadMessage: ((String) -> String)? = null,
    lastDownloadMessage: ((String) -> String)? = null,
    credentialsState: CredentialsState? = null,
    connectContent: @Composable () -> Unit,
) {
    var isDisconnectConfirmationVisible by remember { mutableStateOf(false) }
    var disconnectConfirmed by remember { mutableStateOf(false) }
    val latestUiState by rememberUpdatedState(uiState)
    val latestOnDisconnectClick by rememberUpdatedState(onDisconnectClick)
    val latestOnBackupClick by rememberUpdatedState(onBackupClick)

    SideEffect(uiState is AccountConnectionUiState.Linked, credentialsState) {
        if (uiState is AccountConnectionUiState.Linked) credentialsState?.clear()
    }

    SideEffect(uiState) {
        if (!uiState.canDisconnect()) {
            isDisconnectConfirmationVisible = false
        }
        if (uiState == AccountConnectionUiState.Unlinked) {
            disconnectConfirmed = false
        }
        // A disconnect that failed returns to an idle linked state: allow another attempt.
        if (uiState.canDisconnect()) {
            disconnectConfirmed = false
        }
    }

    when (uiState) {
        AccountConnectionUiState.Loading -> AccountLoading(modifier.fillMaxSize())
        AccountConnectionUiState.Unlinked -> {
            Column(modifier.fillMaxSize().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (description.isNotBlank()) Text(description)
                connectContent()
            }
        }
        is AccountConnectionUiState.Linked -> {
            LinkedAccountDetails(
                modifier = modifier,
                uiState = uiState,
                successMessage = successMessage,
                noSyncMessage = noSyncMessage,
                errorMessage = credentialsState?.syncError,
                onBackupClick = onBackupClick?.let {
                    {
                        if (latestUiState.canDisconnect()) {
                            credentialsState?.syncError = null
                            latestOnBackupClick?.invoke()
                        }
                    }
                },
                onRequestDisconnect = {
                    if (!disconnectConfirmed && latestUiState.canDisconnect()) {
                        isDisconnectConfirmationVisible = true
                    }
                },
                lastUploadMessage = lastUploadMessage,
                lastDownloadMessage = lastDownloadMessage,
            )
        }
    }

    DisconnectConfirmationDialog(
        isVisible = isDisconnectConfirmationVisible,
        message = disconnectMessage,
        uiState = latestUiState,
        disconnectConfirmed = disconnectConfirmed,
        onConfirm = {
            if (!disconnectConfirmed && latestUiState.canDisconnect()) {
                disconnectConfirmed = true
                isDisconnectConfirmationVisible = false
                latestOnDisconnectClick()
            }
        },
        onDismiss = { isDisconnectConfirmationVisible = false },
    )
}

@Composable
private fun LinkedAccountDetails(
    uiState: AccountConnectionUiState.Linked,
    successMessage: String,
    noSyncMessage: String,
    errorMessage: String?,
    onBackupClick: (() -> Unit)?,
    onRequestDisconnect: () -> Unit,
    lastUploadMessage: ((String) -> String)?,
    lastDownloadMessage: ((String) -> String)?,
    modifier: Modifier = Modifier,
) {
    val strings = LocalFeedFlowStrings.current
    val idle = uiState.syncState != AccountSyncUIState.Loading
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        SettingsSection {
            SettingsRow(
                title = successMessage,
                modifier = Modifier.testTag(AccountE2eIds.CONNECTED_MESSAGE),
                leading = {
                    Icon(
                        Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = FeedbackSuccessColor,
                        modifier = Modifier.size(18.dp),
                    )
                },
            )
            uiState.signedInAccount?.let { account ->
                SettingsRow(
                    title = sentenceWithBoldValue(account.username, strings.accountSignedInAs),
                    modifier = Modifier.testTag(AccountE2eIds.SIGNED_IN_LABEL),
                )
                account.serverHost?.let { host ->
                    SettingsRow(title = sentenceWithBoldValue(host, strings.accountServerHost))
                }
            }
            SyncStatus(uiState.syncState, noSyncMessage, lastUploadMessage, lastDownloadMessage)
            if (errorMessage != null && idle) {
                SettingsRow(
                    title = errorMessage,
                    modifier = Modifier
                        .testTag(AccountE2eIds.SYNC_ERROR_MESSAGE)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    leading = {
                        Icon(
                            Icons.Outlined.ErrorOutline,
                            contentDescription = null,
                            tint = JewelTheme.globalColors.text.error,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                )
            }
        }
        SettingsSection {
            if (onBackupClick != null) {
                SettingsActionRow(
                    title = strings.backupButton,
                    onClick = onBackupClick,
                    enabled = idle,
                    modifier = Modifier.testTag("account_backup_button"),
                )
            }
            SettingsActionRow(
                title = strings.accountDisconnectButton,
                onClick = onRequestDisconnect,
                enabled = idle,
                destructive = true,
                modifier = Modifier.testTag(AccountE2eIds.DISCONNECT_BUTTON),
            )
        }
    }
}

private fun sentenceWithBoldValue(value: String, sentence: (String) -> String): AnnotatedString =
    buildAnnotatedString {
        append(sentence(value))
        valueStartIn(sentence)?.let { start ->
            addStyle(SpanStyle(fontWeight = FontWeight.Bold), start, start + value.length)
        }
    }

@Composable
private fun SyncStatus(
    syncState: AccountSyncUIState,
    noSyncMessage: String,
    lastUploadMessage: ((String) -> String)?,
    lastDownloadMessage: ((String) -> String)?,
) {
    // One emitter: the rows stay inside the parent card, which draws separators between them.
    Column {
        when (syncState) {
            AccountSyncUIState.Loading -> SettingsRow(
                title = LocalFeedFlowStrings.current.accountRefreshProgress,
                trailing = { CircularProgressIndicator() },
            )
            AccountSyncUIState.None -> SettingsRow(title = noSyncMessage)
            is AccountSyncUIState.Synced -> {
                syncState.lastUploadDate?.let { date ->
                    lastUploadMessage?.let {
                        SettingsRow(title = it(date), modifier = Modifier.testTag(AccountE2eIds.LAST_SYNC_LABEL))
                    }
                }
                syncState.lastDownloadDate?.let { date ->
                    lastDownloadMessage?.let {
                        SettingsRow(title = it(date), modifier = Modifier.testTag(AccountE2eIds.LAST_SYNC_LABEL))
                    }
                }
            }
        }
    }
}

@Composable
private fun DisconnectConfirmationDialog(
    isVisible: Boolean,
    message: String,
    uiState: AccountConnectionUiState,
    disconnectConfirmed: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (isVisible && !disconnectConfirmed && uiState.canDisconnect()) {
        val strings = LocalFeedFlowStrings.current
        ConfirmationDialog(
            title = strings.accountDisconnectTitle,
            message = message,
            onConfirm = {
                if (!disconnectConfirmed && uiState.canDisconnect()) onConfirm()
            },
            onDismiss = onDismiss,
            confirmLabel = strings.accountDisconnectButton,
            destructive = true,
        )
    }
}

private fun AccountConnectionUiState.canDisconnect(): Boolean =
    this is AccountConnectionUiState.Linked && syncState != AccountSyncUIState.Loading

@Composable
internal fun AccountLoading(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CircularProgressIndicator()
            Text(LocalFeedFlowStrings.current.desktopAccountUpdating)
        }
    }
}

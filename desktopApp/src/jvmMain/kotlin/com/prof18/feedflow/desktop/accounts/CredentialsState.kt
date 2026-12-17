package com.prof18.feedflow.desktop.accounts

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.TextFieldValue
import com.prof18.feedflow.core.model.AccountConnectionUiState
import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.i18n.FeedFlowStrings
import com.prof18.feedflow.shared.presentation.model.ServerAccountError
import com.prof18.feedflow.shared.presentation.model.ServerLoginField
import com.prof18.feedflow.shared.presentation.model.serverAccountErrorMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job

/** An in-memory form draft. It is never saved to preferences or serialized. */
@Stable
internal class CredentialsState(internal val ownerScope: CoroutineScope? = null) {
    var serverUrl by mutableStateOf(TextFieldValue())
    var username by mutableStateOf(TextFieldValue())
    var password by mutableStateOf(TextFieldValue())
    var submissionPending by mutableStateOf(false)
    var validationRequested by mutableStateOf(false)
    var authCode by mutableStateOf(TextFieldValue())
    var authCodePending by mutableStateOf(false)
    var authCodeReady by mutableStateOf(false)
    var connectionError by mutableStateOf<String?>(null)
    var connectionErrorField by mutableStateOf<ServerLoginField?>(null)
    var connectionErrorRevision by mutableIntStateOf(0)

    /**
     * The last failure while linked, shown under the sync status. Unlike [connectionError] it outlives
     * [clear], which runs on every Linked emission; a new sync or unlinking resets it.
     */
    var syncError by mutableStateOf<String?>(null)
    internal var connectionObservationJob: Job? = null
    internal var observedConnectionState: AccountConnectionUiState? = null
    internal var observedLoginLoading: Boolean? = null

    fun firstMissingField(hasServer: Boolean): CredentialFieldType? = when {
        hasServer && serverUrl.text.isBlank() -> CredentialFieldType.SERVER
        username.text.isBlank() -> CredentialFieldType.USERNAME
        password.text.isBlank() -> CredentialFieldType.PASSWORD
        else -> null
    }

    fun submit(hasServer: Boolean, loading: Boolean, onLogin: (String?, String, String) -> Unit) {
        if (loading || submissionPending || firstMissingField(hasServer) != null) return
        submissionPending = true
        onLogin(serverUrl.text.takeIf { hasServer }, username.text, password.text)
    }

    /** Editing a field answers the errors that mark it, and the ones that mark no field. */
    fun clearConnectionError(editedField: ServerLoginField) {
        if (connectionErrorField == null || connectionErrorField == editedField) {
            connectionError = null
            connectionErrorField = null
        }
    }

    fun submitAuthCode(loading: Boolean, onConfirm: (String) -> Unit) {
        if (loading || authCodePending || submissionPending) return
        validationRequested = true
        if (authCode.text.isBlank()) return
        authCodePending = true
        onConfirm(authCode.text)
    }

    fun clear() {
        serverUrl = TextFieldValue()
        username = TextFieldValue()
        password = TextFieldValue()
        submissionPending = false
        validationRequested = false
        authCode = TextFieldValue()
        authCodePending = false
        authCodeReady = false
        connectionError = null
        connectionErrorField = null
    }
}

internal fun CredentialsState.onServerAccountError(
    error: ServerAccountError,
    account: SyncAccounts,
    strings: FeedFlowStrings,
) {
    val message = strings.serverAccountErrorMessage(error, account)
    when (error) {
        is ServerAccountError.Login -> {
            connectionError = message
            connectionErrorField = error.field
        }
        is ServerAccountError.Sync -> syncError = message
    }
    connectionErrorRevision++
    submissionPending = false
}

internal enum class CredentialFieldType { SERVER, USERNAME, PASSWORD }

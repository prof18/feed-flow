package com.prof18.feedflow.android.ui.accounts

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.prof18.feedflow.android.ui.components.ConfirmationDialog
import com.prof18.feedflow.android.ui.style.Spacing
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings
import com.prof18.feedflow.shared.presentation.model.ServerLoginField

/** The login form of the services that own their feeds. A null [serverUrlHint] means no Server URL field. */
@Composable
fun ServerLoginForm(
    serverUrlHint: String?,
    usernameHint: String?,
    isUsernameEmail: Boolean,
    passwordHint: String,
    isLoginLoading: Boolean,
    hasLocalSubscriptions: Boolean,
    errorMessage: String?,
    errorField: ServerLoginField?,
    onErrorEdited: () -> Unit,
    onLoginClick: (serverUrl: String, username: String, password: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalFeedFlowStrings.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val form = remember { LoginFormState(hasServerUrl = serverUrlHint != null) }
    var showReplaceWarning by remember { mutableStateOf(false) }

    fun submit() {
        keyboardController?.hide()
        onLoginClick(form.serverUrl, form.username, form.password)
    }

    fun requestConnect() {
        if (isLoginLoading || !form.validate()) return
        if (hasLocalSubscriptions) showReplaceWarning = true else submit()
    }

    fun errorOn(field: ServerLoginField?): String? = errorMessage.takeIf { errorField == field }

    fun onFieldEdited(field: ServerLoginField) {
        if (errorOn(field) != null || errorOn(null) != null) onErrorEdited()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(Spacing.regular),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (serverUrlHint != null) {
            ServerUrlField(
                value = form.serverUrl,
                onValueChange = {
                    form.serverUrl = it
                    onFieldEdited(ServerLoginField.ServerUrl)
                },
                hint = serverUrlHint,
                error = strings.desktopAccountServerRequired.takeIf { form.showsRequired(LoginFormField.ServerUrl) }
                    ?: errorOn(ServerLoginField.ServerUrl),
                enabled = !isLoginLoading,
                modifier = Modifier.focusRequester(form.focusRequesters.getValue(LoginFormField.ServerUrl)),
            )
        }

        UsernameField(
            value = form.username,
            onValueChange = {
                form.username = it
                onFieldEdited(ServerLoginField.Credentials)
            },
            isEmail = isUsernameEmail,
            hint = usernameHint,
            error = strings.desktopAccountUsernameRequired.takeIf { form.showsRequired(LoginFormField.Username) },
            isRejected = errorOn(ServerLoginField.Credentials) != null,
            enabled = !isLoginLoading,
            modifier = Modifier.focusRequester(form.focusRequesters.getValue(LoginFormField.Username)),
        )

        PasswordField(
            value = form.password,
            onValueChange = {
                form.password = it
                onFieldEdited(ServerLoginField.Credentials)
            },
            hint = passwordHint,
            error = strings.desktopAccountPasswordRequired.takeIf { form.showsRequired(LoginFormField.Password) }
                ?: errorOn(ServerLoginField.Credentials),
            enabled = !isLoginLoading,
            onGo = ::requestConnect,
            modifier = Modifier.focusRequester(form.focusRequesters.getValue(LoginFormField.Password)),
        )

        errorOn(null)?.let { message ->
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .fillMaxWidth()
                    .padding(bottom = Spacing.small),
            )
        }

        ServerAccountConnectButton(
            isLoginLoading = isLoginLoading,
            hasLocalSubscriptions = hasLocalSubscriptions,
            onConnectClick = ::requestConnect,
        )
    }

    if (showReplaceWarning && hasLocalSubscriptions) {
        ConfirmationDialog(
            title = strings.serverAccountReplaceLocalTitle,
            message = strings.serverAccountReplaceLocalMessage,
            confirmButtonText = strings.serverAccountReplaceAndConnectButton,
            onConfirm = ::submit,
            onDismiss = { showReplaceWarning = false },
            isDestructive = true,
        )
    }
}

@Composable
private fun ServerUrlField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    error: String?,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(LocalFeedFlowStrings.current.accountTextFieldServerUrl) },
        modifier = modifier
            .testTag(AccountE2eIds.SERVER_URL_INPUT)
            .spokenError(error)
            .fillMaxWidth()
            .padding(bottom = Spacing.regular),
        enabled = enabled,
        isError = error != null,
        supportingText = { Text(error ?: hint) },
        keyboardOptions = credentialKeyboardOptions(KeyboardType.Uri, ImeAction.Next),
        singleLine = true,
    )
}

@Composable
private fun UsernameField(
    value: String,
    onValueChange: (String) -> Unit,
    isEmail: Boolean,
    hint: String?,
    error: String?,
    isRejected: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(LocalFeedFlowStrings.current.accountTextFieldUsername) },
        modifier = modifier
            .testTag(AccountE2eIds.USERNAME_INPUT)
            .spokenError(error)
            .semantics { contentType = ContentType.Username }
            .fillMaxWidth()
            .padding(bottom = Spacing.regular),
        enabled = enabled,
        isError = isRejected || error != null,
        supportingText = (error ?: hint)?.let { text -> { Text(text) } },
        keyboardOptions = credentialKeyboardOptions(
            keyboardType = if (isEmail) KeyboardType.Email else KeyboardType.Text,
            imeAction = ImeAction.Next,
        ),
        singleLine = true,
    )
}

@Composable
private fun PasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    error: String?,
    enabled: Boolean,
    onGo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalFeedFlowStrings.current
    var isVisible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(strings.accountTextFieldPassword) },
        modifier = modifier
            .testTag(AccountE2eIds.PASSWORD_INPUT)
            .spokenError(error)
            .semantics { contentType = ContentType.Password }
            .fillMaxWidth()
            .padding(bottom = Spacing.medium),
        enabled = enabled,
        isError = error != null,
        supportingText = { Text(error ?: hint) },
        visualTransformation = if (isVisible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(
                modifier = Modifier.testTag(AccountE2eIds.PASSWORD_VISIBILITY),
                onClick = { isVisible = !isVisible },
            ) {
                Icon(
                    imageVector = if (isVisible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                    contentDescription = if (isVisible) {
                        strings.desktopAccountHidePassword
                    } else {
                        strings.desktopAccountShowPassword
                    },
                )
            }
        },
        keyboardOptions = credentialKeyboardOptions(KeyboardType.Password, ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { onGo() }),
        singleLine = true,
    )
}

/** Screen readers announce the message when it appears, and read it with the field. */
private fun Modifier.spokenError(message: String?): Modifier =
    if (message == null) {
        this
    } else {
        semantics {
            error(message)
            liveRegion = LiveRegionMode.Polite
        }
    }

private fun credentialKeyboardOptions(keyboardType: KeyboardType, imeAction: ImeAction) = KeyboardOptions(
    capitalization = KeyboardCapitalization.None,
    autoCorrectEnabled = false,
    keyboardType = keyboardType,
    imeAction = imeAction,
)

private enum class LoginFormField { ServerUrl, Username, Password }

@Stable
private class LoginFormState(private val hasServerUrl: Boolean) {
    var serverUrl by mutableStateOf("")
    var username by mutableStateOf("")
    var password by mutableStateOf("")
    private var isValidationRequested by mutableStateOf(false)

    val focusRequesters = LoginFormField.entries.associateWith { FocusRequester() }

    fun showsRequired(field: LoginFormField): Boolean = isValidationRequested && isMissing(field)

    /** Marks the empty fields and focuses the first one. Returns whether the form is complete. */
    fun validate(): Boolean {
        isValidationRequested = true
        val missingField = LoginFormField.entries.firstOrNull(::isMissing) ?: return true
        focusRequesters.getValue(missingField).requestFocus()
        return false
    }

    private fun isMissing(field: LoginFormField): Boolean = when (field) {
        LoginFormField.ServerUrl -> hasServerUrl && serverUrl.isBlank()
        LoginFormField.Username -> username.isBlank()
        LoginFormField.Password -> password.isBlank()
    }
}

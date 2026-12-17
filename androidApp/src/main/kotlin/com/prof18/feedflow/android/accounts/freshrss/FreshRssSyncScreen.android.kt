package com.prof18.feedflow.android.accounts.freshrss

import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prof18.feedflow.android.accounts.rememberServerLoginError
import com.prof18.feedflow.android.ui.accounts.freshrss.FreshRssSyncContent
import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.shared.presentation.FreshRssSyncViewModel
import org.koin.compose.viewmodel.koinViewModel

@Composable
internal fun FreshRssSyncScreen(
    navigateBack: () -> Unit,
) {
    val viewModel = koinViewModel<FreshRssSyncViewModel>()

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isLoginLoading by viewModel.loginLoading.collectAsStateWithLifecycle()
    val hasLocalSubscriptions by viewModel.hasLocalSubscriptions.collectAsStateWithLifecycle(initialValue = false)

    val snackbarHostState = remember { SnackbarHostState() }
    var loginError by rememberServerLoginError(
        errorState = viewModel.errorState,
        account = SyncAccounts.FRESH_RSS,
        snackbarHostState = snackbarHostState,
    )

    FreshRssSyncContent(
        uiState = uiState,
        isLoginLoading = isLoginLoading,
        hasLocalSubscriptions = hasLocalSubscriptions,
        loginError = loginError,
        onBackClick = navigateBack,
        onLoginClick = { serverUrl, username, password ->
            loginError = null
            viewModel.login(username, password, serverUrl)
        },
        onLoginErrorEdited = { loginError = null },
        onDisconnectClick = {
            viewModel.disconnect()
        },
        snackbarHost = {
            SnackbarHost(snackbarHostState)
        },
    )
}

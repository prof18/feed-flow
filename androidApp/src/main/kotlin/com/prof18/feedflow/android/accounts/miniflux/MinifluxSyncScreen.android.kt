package com.prof18.feedflow.android.accounts.miniflux

import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prof18.feedflow.android.accounts.rememberServerLoginError
import com.prof18.feedflow.android.ui.accounts.miniflux.MinifluxSyncContent
import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.shared.presentation.MinifluxSyncViewModel
import org.koin.compose.viewmodel.koinViewModel

@Composable
internal fun MinifluxSyncScreen(
    navigateBack: () -> Unit,
) {
    val viewModel = koinViewModel<MinifluxSyncViewModel>()

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isLoginLoading by viewModel.loginLoading.collectAsStateWithLifecycle()
    val hasLocalSubscriptions by viewModel.hasLocalSubscriptions.collectAsStateWithLifecycle(initialValue = false)

    val snackbarHostState = remember { SnackbarHostState() }
    var loginError by rememberServerLoginError(
        errorState = viewModel.errorState,
        account = SyncAccounts.MINIFLUX,
        snackbarHostState = snackbarHostState,
    )

    MinifluxSyncContent(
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

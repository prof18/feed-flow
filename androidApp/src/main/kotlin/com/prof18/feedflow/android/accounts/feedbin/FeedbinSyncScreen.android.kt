package com.prof18.feedflow.android.accounts.feedbin

import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prof18.feedflow.android.accounts.rememberServerLoginError
import com.prof18.feedflow.android.ui.accounts.feedbin.FeedbinSyncContent
import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.shared.presentation.FeedbinSyncViewModel
import org.koin.compose.viewmodel.koinViewModel

@Composable
internal fun FeedbinSyncScreen(
    navigateBack: () -> Unit,
) {
    val viewModel = koinViewModel<FeedbinSyncViewModel>()

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isLoginLoading by viewModel.loginLoading.collectAsStateWithLifecycle()
    val hasLocalSubscriptions by viewModel.hasLocalSubscriptions.collectAsStateWithLifecycle(initialValue = false)

    val snackbarHostState = remember { SnackbarHostState() }
    var loginError by rememberServerLoginError(
        errorState = viewModel.errorState,
        account = SyncAccounts.FEEDBIN,
        snackbarHostState = snackbarHostState,
    )

    FeedbinSyncContent(
        uiState = uiState,
        isLoginLoading = isLoginLoading,
        hasLocalSubscriptions = hasLocalSubscriptions,
        loginError = loginError,
        onBackClick = navigateBack,
        onLoginClick = { username, password ->
            loginError = null
            viewModel.login(username, password)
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

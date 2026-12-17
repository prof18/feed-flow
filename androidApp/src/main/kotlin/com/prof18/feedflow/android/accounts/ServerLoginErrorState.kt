package com.prof18.feedflow.android.accounts

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings
import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.shared.presentation.model.ServerAccountError
import com.prof18.feedflow.shared.presentation.model.serverAccountErrorMessage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** Keeps the last login error for the form. Sync errors go to the snackbar: the form is gone by then. */
@Composable
internal fun rememberServerLoginError(
    errorState: Flow<ServerAccountError>,
    account: SyncAccounts,
    snackbarHostState: SnackbarHostState,
): MutableState<ServerAccountError.Login?> {
    val strings = LocalFeedFlowStrings.current
    val loginError = remember { mutableStateOf<ServerAccountError.Login?>(null) }
    LaunchedEffect(errorState) {
        errorState.collect { error ->
            when (error) {
                is ServerAccountError.Login -> loginError.value = error
                is ServerAccountError.Sync -> launch {
                    snackbarHostState.showSnackbar(
                        message = strings.serverAccountErrorMessage(error, account),
                        duration = SnackbarDuration.Long,
                    )
                }
            }
        }
    }
    return loginError
}

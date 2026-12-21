package com.prof18.feedflow.android.ui.accounts.freshrss

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import com.prof18.feedflow.android.ui.accounts.AccountE2eIds
import com.prof18.feedflow.android.ui.accounts.DisconnectAccountItem
import com.prof18.feedflow.android.ui.accounts.DisconnectAccountKind
import com.prof18.feedflow.android.ui.accounts.ServerLoginForm
import com.prof18.feedflow.android.ui.accounts.SignedInAccountLines
import com.prof18.feedflow.android.ui.style.Spacing
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings
import com.prof18.feedflow.core.model.AccountConnectionUiState
import com.prof18.feedflow.core.model.AccountSyncUIState
import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.shared.presentation.model.ServerAccountError
import com.prof18.feedflow.shared.presentation.model.serverAccountErrorMessage

@Composable
fun FreshRssSyncContent(
    uiState: AccountConnectionUiState,
    isLoginLoading: Boolean,
    hasLocalSubscriptions: Boolean,
    loginError: ServerAccountError.Login?,
    onBackClick: () -> Unit,
    onDisconnectClick: () -> Unit,
    onLoginErrorEdited: () -> Unit,
    onLoginClick: (serverUrl: String, username: String, password: String) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHost: @Composable () -> Unit = {
    },
    showNavigateBack: Boolean = true,
) {
    val strings = LocalFeedFlowStrings.current
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    if (showNavigateBack) {
                        IconButton(onClick = {
                            onBackClick()
                        }) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = null,
                            )
                        }
                    }
                },
                title = {
                    Text(text = "FreshRSS")
                },
            )
        },
        snackbarHost = snackbarHost,
    ) { paddingValues ->
        val layoutDir = LocalLayoutDirection.current
        Column(
            modifier = Modifier
                .padding(top = paddingValues.calculateTopPadding())
                .padding(start = paddingValues.calculateLeftPadding(layoutDir))
                .padding(end = paddingValues.calculateRightPadding(layoutDir)),
        ) {
            when (uiState) {
                is AccountConnectionUiState.Linked -> ConnectedView(
                    uiState = uiState,
                    onDisconnectClick = onDisconnectClick,
                )

                AccountConnectionUiState.Loading -> LoadingView()
                AccountConnectionUiState.Unlinked -> ServerLoginForm(
                    serverUrlHint = strings.freshRssUrlHint("https://mydomain.com/api/greader.php"),
                    usernameHint = null,
                    isUsernameEmail = false,
                    passwordHint = strings.freshRssPasswordHint,
                    isLoginLoading = isLoginLoading,
                    hasLocalSubscriptions = hasLocalSubscriptions,
                    errorMessage = loginError?.let {
                        strings.serverAccountErrorMessage(it, SyncAccounts.FRESH_RSS)
                    },
                    errorField = loginError?.field,
                    onErrorEdited = onLoginErrorEdited,
                    onLoginClick = onLoginClick,
                )
            }

            Spacer(modifier = Modifier.height(paddingValues.calculateBottomPadding()))
        }
    }
}

@Composable
private fun LoadingView() {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize(),
    ) {
        CircularProgressIndicator()
    }
}

@Composable
private fun ConnectedView(
    uiState: AccountConnectionUiState.Linked,
    onDisconnectClick: () -> Unit,
) {
    val scrollableState = rememberScrollState()
    Column(
        Modifier.verticalScroll(scrollableState),
    ) {
        Text(
            text = LocalFeedFlowStrings.current.freshRssAccountConnected,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier
                .testTag(AccountE2eIds.CONNECTED_MESSAGE)
                .padding(horizontal = Spacing.regular),
        )

        uiState.signedInAccount?.let { SignedInAccountLines(it) }

        when (val syncState = uiState.syncState) {
            AccountSyncUIState.Loading -> {
                Row(
                    modifier = Modifier
                        .padding(
                            top = Spacing.regular,
                            start = Spacing.regular,
                            end = Spacing.regular,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator()
                    Text(
                        text = LocalFeedFlowStrings.current.accountRefreshProgress,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(start = Spacing.small),
                    )
                }
            }

            AccountSyncUIState.None -> {
                Text(
                    text = LocalFeedFlowStrings.current.noFreshRssSyncYet,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier
                        .padding(horizontal = Spacing.regular)
                        .padding(top = Spacing.small),
                )
            }

            is AccountSyncUIState.Synced -> {
                val lastDownload = syncState.lastDownloadDate
                if (lastDownload != null) {
                    Text(
                        modifier = Modifier
                            .testTag(AccountE2eIds.LAST_SYNC_LABEL)
                            .padding(horizontal = Spacing.regular)
                            .padding(top = Spacing.small),
                        text = LocalFeedFlowStrings.current.freshRssLastSync(lastDownload),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        DisconnectAccountItem(
            modifier = Modifier.padding(top = Spacing.regular),
            kind = DisconnectAccountKind.ReaderService,
            isEnabled = uiState.syncState !is AccountSyncUIState.Loading,
            onConfirm = onDisconnectClick,
        )
    }
}

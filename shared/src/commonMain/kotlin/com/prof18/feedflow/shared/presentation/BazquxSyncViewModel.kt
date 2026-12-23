package com.prof18.feedflow.shared.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.prof18.feedflow.core.domain.DateFormatter
import com.prof18.feedflow.core.model.AccountConnectionUiState
import com.prof18.feedflow.core.model.AccountSyncUIState
import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.core.model.fold
import com.prof18.feedflow.feedsync.greader.domain.GReaderRepository
import com.prof18.feedflow.shared.domain.feed.FeedStateRepository
import com.prof18.feedflow.shared.domain.feed.ReaderBacklogDownloader
import com.prof18.feedflow.shared.domain.feedsync.AccountsRepository
import com.prof18.feedflow.shared.presentation.model.ServerAccountError
import com.prof18.feedflow.shared.presentation.model.loginField
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class BazquxSyncViewModel internal constructor(
    private val gReaderRepository: GReaderRepository,
    private val accountsRepository: AccountsRepository,
    private val dateFormatter: DateFormatter,
    private val feedStateRepository: FeedStateRepository,
    private val readerBacklogDownloader: ReaderBacklogDownloader,
) : ViewModel() {

    private val uiMutableState: MutableStateFlow<AccountConnectionUiState> = MutableStateFlow(
        AccountConnectionUiState.Unlinked,
    )
    val uiState = uiMutableState.asStateFlow()

    private val errorMutableState: MutableSharedFlow<ServerAccountError> = MutableSharedFlow()
    val errorState = errorMutableState.asSharedFlow()

    private val loginLoadingMutableState: MutableStateFlow<Boolean> = MutableStateFlow(false)
    val loginLoading = loginLoadingMutableState.asStateFlow()
    val hasLocalSubscriptions = accountsRepository.hasLocalSubscriptions

    init {
        uiMutableState.update { AccountConnectionUiState.Loading }
        if (gReaderRepository.isAccountSet()) {
            uiMutableState.update {
                AccountConnectionUiState.Linked(
                    syncState = getSyncState(),
                    signedInAccount = accountsRepository.getSignedInAccount(),
                )
            }
        } else {
            uiMutableState.update { AccountConnectionUiState.Unlinked }
        }
    }

    fun login(
        username: String,
        password: String,
    ) {
        if (!loginLoadingMutableState.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            gReaderRepository.login(
                username,
                password,
                BAZQUX_BASE_URL,
            ).fold(
                onFailure = {
                    errorMutableState.emit(ServerAccountError.Login(it, it.loginField(SyncAccounts.BAZQUX)))
                    loginLoadingMutableState.update { false }
                },
                onSuccess = {
                    accountsRepository.setBazquxAccount()
                    uiMutableState.update {
                        AccountConnectionUiState.Linked(
                            syncState = AccountSyncUIState.Loading,
                            signedInAccount = accountsRepository.getSignedInAccount(),
                        )
                    }
                    loginLoadingMutableState.update { false }
                    gReaderRepository.sync()
                        .fold(
                            onFailure = {
                                errorMutableState.emit(ServerAccountError.Sync(it))
                                uiMutableState.update {
                                    AccountConnectionUiState.Linked(
                                        syncState = getSyncState(),
                                        signedInAccount = accountsRepository.getSignedInAccount(),
                                    )
                                }
                            },
                            onSuccess = { firstBatch ->
                                gReaderRepository.updateFavicons()
                                feedStateRepository.getFeeds()
                                uiMutableState.update {
                                    AccountConnectionUiState.Linked(
                                        syncState = getSyncState(),
                                        signedInAccount = accountsRepository.getSignedInAccount(),
                                    )
                                }
                                // The first batch is in: the rest arrives while the user reads.
                                readerBacklogDownloader.start(firstBatch)
                            },
                        )
                },
            )
        }
    }

    private fun getSyncState(): AccountSyncUIState {
        return when {
            gReaderRepository.getLastSyncDate() != null -> {
                AccountSyncUIState.Synced(
                    lastDownloadDate = getLastDownloadDate(),
                    lastUploadDate = null,
                )
            }

            else -> AccountSyncUIState.None
        }
    }

    @Suppress("MagicNumber")
    private fun getLastDownloadDate(): String? =
        gReaderRepository.getLastSyncDate()?.let { timestamp ->
            dateFormatter.formatDateForLastRefresh(timestamp * 1000)
        }

    fun disconnect() {
        viewModelScope.launch {
            uiMutableState.update { AccountConnectionUiState.Loading }
            gReaderRepository.disconnect()
            accountsRepository.clearAccount()
            feedStateRepository.getFeeds()
            uiMutableState.update { AccountConnectionUiState.Unlinked }
        }
    }

    companion object {
        private const val BAZQUX_BASE_URL = "https://bazqux.com"
    }
}

package com.prof18.feedflow.shared.domain.feedsync

import com.prof18.feedflow.core.model.SignedInAccount
import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.core.utils.AppConfig
import com.prof18.feedflow.core.utils.DispatcherProvider
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.feedsync.dropbox.DropboxSettings
import com.prof18.feedflow.feedsync.feedbin.domain.FeedbinRepository
import com.prof18.feedflow.feedsync.googledrive.GoogleDriveSettings
import com.prof18.feedflow.feedsync.greader.domain.GReaderRepository
import com.prof18.feedflow.feedsync.icloud.ICloudSettings
import com.prof18.feedflow.feedsync.networkcore.NetworkSettings
import com.prof18.feedflow.shared.data.SettingsRepository
import com.prof18.feedflow.shared.domain.model.CurrentOS
import io.ktor.http.Url
import io.ktor.http.hostWithPortIfSpecified
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

internal class AccountsRepository(
    private val currentOS: CurrentOS,
    private val dropboxSettings: DropboxSettings,
    private val googleDriveSettings: GoogleDriveSettings,
    private val icloudSettings: ICloudSettings,
    private val appConfig: AppConfig,
    private val gReaderRepository: GReaderRepository,
    private val networkSettings: NetworkSettings,
    private val feedbinRepository: FeedbinRepository,
    private val databaseHelper: DatabaseHelper,
    private val settingsRepository: SettingsRepository,
    private val dispatcherProvider: DispatcherProvider,
) {
    private val currentAccountMutableState = MutableStateFlow(SyncAccounts.LOCAL)
    val currentAccountState = currentAccountMutableState.asStateFlow()
    val hasLocalSubscriptions = databaseHelper.getFeedSourcesFlow()
        .map { feedSources -> feedSources.isNotEmpty() }
        .distinctUntilChanged()

    init {
        restoreAccounts()
    }

    fun getValidAccounts(): List<SyncAccounts> =
        buildList {
            when (currentOS) {
                CurrentOS.Android -> {
                    generateAndroidAccounts()
                }
                CurrentOS.Desktop.Linux -> {
                    generateLinuxAccounts()
                }
                CurrentOS.Desktop.Mac -> {
                    generateMacOSAccounts()
                }
                CurrentOS.Desktop.Windows -> {
                    generateWindowsAccounts()
                }
                CurrentOS.Ios -> {
                    generateIOSAccounts()
                }
            }
        }

    private fun MutableList<SyncAccounts>.generateWindowsAccounts() {
        if (appConfig.isDropboxSyncEnabled) {
            add(SyncAccounts.DROPBOX)
        }
        if (appConfig.isGoogleDriveSyncEnabled) {
            add(SyncAccounts.GOOGLE_DRIVE)
        }
        add(SyncAccounts.FRESH_RSS)
        add(SyncAccounts.MINIFLUX)
        add(SyncAccounts.FEEDBIN)
        add(SyncAccounts.BAZQUX)
    }

    private fun MutableList<SyncAccounts>.generateMacOSAccounts() {
        if (appConfig.isIcloudSyncEnabled) {
            add(SyncAccounts.ICLOUD)
        }
        if (appConfig.isDropboxSyncEnabled) {
            add(SyncAccounts.DROPBOX)
        }
        if (appConfig.isGoogleDriveSyncEnabled) {
            add(SyncAccounts.GOOGLE_DRIVE)
        }
        add(SyncAccounts.FRESH_RSS)
        add(SyncAccounts.MINIFLUX)
        add(SyncAccounts.FEEDBIN)
        add(SyncAccounts.BAZQUX)
    }

    private fun MutableList<SyncAccounts>.generateLinuxAccounts() {
        if (appConfig.isDropboxSyncEnabled) {
            add(SyncAccounts.DROPBOX)
        }
        if (appConfig.isGoogleDriveSyncEnabled) {
            add(SyncAccounts.GOOGLE_DRIVE)
        }
        add(SyncAccounts.FRESH_RSS)
        add(SyncAccounts.MINIFLUX)
        add(SyncAccounts.FEEDBIN)
        add(SyncAccounts.BAZQUX)
    }

    private fun MutableList<SyncAccounts>.generateAndroidAccounts() {
        if (appConfig.isDropboxSyncEnabled) {
            add(SyncAccounts.DROPBOX)
        }
        if (appConfig.isGoogleDriveSyncEnabled) {
            add(SyncAccounts.GOOGLE_DRIVE)
        }
        add(SyncAccounts.FRESH_RSS)
        add(SyncAccounts.MINIFLUX)
        add(SyncAccounts.FEEDBIN)
        add(SyncAccounts.BAZQUX)
    }

    private fun MutableList<SyncAccounts>.generateIOSAccounts() {
        if (appConfig.isIcloudSyncEnabled) {
            add(SyncAccounts.ICLOUD)
        }
        if (appConfig.isDropboxSyncEnabled) {
            add(SyncAccounts.DROPBOX)
        }
        if (appConfig.isGoogleDriveSyncEnabled) {
            add(SyncAccounts.GOOGLE_DRIVE)
        }
        add(SyncAccounts.FRESH_RSS)
        add(SyncAccounts.MINIFLUX)
        add(SyncAccounts.FEEDBIN)
        add(SyncAccounts.BAZQUX)
    }

    suspend fun setDropboxAccount() = accountChange {
        clearOtherSyncCredentials(except = SyncAccounts.DROPBOX)
        currentAccountMutableState.value = SyncAccounts.DROPBOX
    }

    suspend fun setGoogleDriveAccount() = accountChange {
        clearOtherSyncCredentials(except = SyncAccounts.GOOGLE_DRIVE)
        currentAccountMutableState.value = SyncAccounts.GOOGLE_DRIVE
    }

    suspend fun setICloudAccount() = accountChange {
        clearOtherSyncCredentials(except = SyncAccounts.ICLOUD)
        currentAccountMutableState.value = SyncAccounts.ICLOUD
    }

    suspend fun setFreshRssAccount() = accountChange {
        clearOtherSyncCredentials(except = SyncAccounts.FRESH_RSS)
        networkSettings.setSyncAccountType(SyncAccounts.FRESH_RSS)
        networkSettings.clearLastSyncDate()
        currentAccountMutableState.value = SyncAccounts.FRESH_RSS
    }

    suspend fun setMinifluxAccount() = accountChange {
        clearOtherSyncCredentials(except = SyncAccounts.MINIFLUX)
        networkSettings.setSyncAccountType(SyncAccounts.MINIFLUX)
        networkSettings.clearLastSyncDate()
        currentAccountMutableState.value = SyncAccounts.MINIFLUX
    }

    suspend fun setFeedbinAccount() = accountChange {
        clearOtherSyncCredentials(except = SyncAccounts.FEEDBIN)
        networkSettings.setSyncAccountType(SyncAccounts.FEEDBIN)
        networkSettings.clearLastSyncDate()
        currentAccountMutableState.value = SyncAccounts.FEEDBIN
    }

    suspend fun setBazquxAccount() = accountChange {
        clearOtherSyncCredentials(except = SyncAccounts.BAZQUX)
        networkSettings.setSyncAccountType(SyncAccounts.BAZQUX)
        networkSettings.clearLastSyncDate()
        currentAccountMutableState.value = SyncAccounts.BAZQUX
    }

    suspend fun clearAccount() = accountChange {
        settingsRepository.rotateCloudSyncSession()
        databaseHelper.deleteAllReadStatusPendingActions()
        currentAccountMutableState.value = SyncAccounts.LOCAL
    }

    suspend fun clearAllAccounts() = accountChange {
        databaseHelper.deleteAllReadStatusPendingActions()
        clearOtherSyncCredentials(except = SyncAccounts.LOCAL)
        currentAccountMutableState.value = SyncAccounts.LOCAL
    }

    // Rotating the session waits for the cloud sync lock. A started change always finishes, so a cancelled
    // caller never leaves a rotated session without its credentials cleared or its account state updated.
    private suspend fun accountChange(change: suspend () -> Unit) =
        withContext(dispatcherProvider.io + NonCancellable) { change() }

    private fun clearOtherSyncCredentials(except: SyncAccounts) {
        settingsRepository.rotateCloudSyncSession()
        if (except != SyncAccounts.DROPBOX) {
            dropboxSettings.clearDropboxData()
        }
        if (except != SyncAccounts.GOOGLE_DRIVE) {
            googleDriveSettings.clearAll()
        }
        if (except != SyncAccounts.ICLOUD) {
            icloudSettings.setUseICloud(false)
        }
        if (except != SyncAccounts.FRESH_RSS &&
            except != SyncAccounts.MINIFLUX &&
            except != SyncAccounts.BAZQUX &&
            except != SyncAccounts.FEEDBIN
        ) {
            networkSettings.deleteAll()
        }
    }

    fun getCurrentSyncAccount(): SyncAccounts {
        val dropboxSettings = dropboxSettings.getDropboxData()
        if (dropboxSettings != null) {
            return SyncAccounts.DROPBOX
        }
        if (googleDriveSettings.isGoogleDriveLinked()) {
            return SyncAccounts.GOOGLE_DRIVE
        }
        if (currentOS == CurrentOS.Ios || currentOS == CurrentOS.Desktop.Mac) {
            val useICloud = icloudSettings.getUseICloud()
            if (useICloud) {
                return SyncAccounts.ICLOUD
            }
        }
        if (gReaderRepository.isAccountSet()) {
            return networkSettings.getSyncAccountType() ?: SyncAccounts.LOCAL
        }
        if (feedbinRepository.isAccountSet()) {
            return SyncAccounts.FEEDBIN
        }
        return SyncAccounts.LOCAL
    }

    // BazQux and Feedbin have a fixed server the user never typed, so only the self-hosted services show one.
    fun getSignedInAccount(): SignedInAccount? {
        val username = networkSettings.getSyncUsername().ifEmpty { return null }
        val serverHost = when (networkSettings.getSyncAccountType()) {
            SyncAccounts.FRESH_RSS, SyncAccounts.MINIFLUX ->
                Url(networkSettings.getSyncUrl()).hostWithPortIfSpecified
            else -> null
        }
        return SignedInAccount(username, serverHost)
    }

    fun isSyncEnabled(): Boolean {
        val currentSyncAccount = getCurrentSyncAccount()
        return currentSyncAccount == SyncAccounts.ICLOUD ||
            currentSyncAccount == SyncAccounts.DROPBOX ||
            currentSyncAccount == SyncAccounts.GOOGLE_DRIVE
    }

    private fun restoreAccounts() {
        currentAccountMutableState.update {
            getCurrentSyncAccount()
        }
    }
}

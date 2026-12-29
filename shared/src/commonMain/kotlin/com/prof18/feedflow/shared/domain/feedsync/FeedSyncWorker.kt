package com.prof18.feedflow.shared.domain.feedsync

import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.core.model.SyncDownloadError
import com.prof18.feedflow.core.model.SyncResult

internal interface FeedSyncWorker {
    /**
     * The job will be enqueued not done immediately
     */
    fun upload()

    /**
     * It's always immediate, without waiting
     *
     * @param replaceDamagedBackup overwrites a cloud backup that fails its integrity check with this device's
     * data. Edits that other devices uploaded and this one never downloaded are lost, so only an explicit user
     * request may set it.
     */
    suspend fun uploadImmediate(replaceDamagedBackup: Boolean = false)

    suspend fun download(isFirstSync: Boolean = false): SyncResult

    suspend fun syncFeedSources(): SyncResult

    suspend fun syncFeedItems(): SyncResult
}

internal fun syncDownloadErrorForAccount(account: SyncAccounts): SyncDownloadError =
    when (account) {
        SyncAccounts.GOOGLE_DRIVE -> SyncDownloadError.GoogleDriveDownloadFailed
        SyncAccounts.ICLOUD -> SyncDownloadError.ICloudDownloadFailed
        SyncAccounts.DROPBOX,
        SyncAccounts.LOCAL,
        SyncAccounts.FRESH_RSS,
        SyncAccounts.MINIFLUX,
        SyncAccounts.BAZQUX,
        SyncAccounts.FEEDBIN,
        -> SyncDownloadError.DropboxDownloadFailed
    }

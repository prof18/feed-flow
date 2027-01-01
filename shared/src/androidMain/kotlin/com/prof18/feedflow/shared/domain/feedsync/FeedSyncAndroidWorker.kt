package com.prof18.feedflow.shared.domain.feedsync

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkRequest
import co.touchlab.kermit.Logger
import com.prof18.feedflow.core.model.CloudBackupNotFoundException
import com.prof18.feedflow.core.model.ErrorCode
import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.core.model.SyncFeedError
import com.prof18.feedflow.core.model.SyncResult
import com.prof18.feedflow.core.model.SyncUploadError
import com.prof18.feedflow.core.utils.DispatcherProvider
import com.prof18.feedflow.core.utils.FeedSyncMessageQueue
import com.prof18.feedflow.feedsync.database.data.DamagedSyncDatabaseException
import com.prof18.feedflow.feedsync.database.data.prepareSyncDatabaseFile
import com.prof18.feedflow.feedsync.dropbox.DropboxDataSource
import com.prof18.feedflow.feedsync.dropbox.DropboxDownloadParam
import com.prof18.feedflow.feedsync.dropbox.DropboxNeedsReAuthException
import com.prof18.feedflow.feedsync.dropbox.DropboxSettings
import com.prof18.feedflow.feedsync.dropbox.DropboxStringCredentials
import com.prof18.feedflow.feedsync.dropbox.DropboxUploadConflictException
import com.prof18.feedflow.feedsync.dropbox.DropboxUploadParam
import com.prof18.feedflow.feedsync.googledrive.GoogleDriveDataSourceAndroid
import com.prof18.feedflow.feedsync.googledrive.GoogleDriveDownloadParam
import com.prof18.feedflow.feedsync.googledrive.GoogleDriveNeedsReAuthException
import com.prof18.feedflow.feedsync.googledrive.GoogleDriveSettings
import com.prof18.feedflow.feedsync.googledrive.GoogleDriveUploadParam
import com.prof18.feedflow.shared.data.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.time.Clock

internal class FeedSyncAndroidWorker(
    private val context: Context,
    private val dropboxDataSource: DropboxDataSource,
    private val googleDriveDataSource: GoogleDriveDataSourceAndroid,
    private val syncDatabaseFileProvider: SyncDatabaseFileProvider,
    private val logger: Logger,
    private val feedSyncer: FeedSyncer,
    private val pendingCloudChanges: PendingCloudChangesManager,
    private val feedSyncMessageQueue: FeedSyncMessageQueue,
    private val dispatcherProvider: DispatcherProvider,
    private val dropboxSettings: DropboxSettings,
    private val googleDriveSettings: GoogleDriveSettings,
    private val settingsRepository: SettingsRepository,
    private val accountsRepository: AccountsRepository,
) : FeedSyncWorker {

    private val mutex = Mutex()
    private var downloadSession: String? = null
    private var dropboxRevision: String? = null

    override suspend fun uploadImmediate(replaceDamagedBackup: Boolean) {
        logger.d { "Start Immediate upload" }
        performUpload(replaceDamagedBackup)
    }

    override fun upload() {
        logger.d { "Enqueue upload" }
        val uploadWorkRequest: WorkRequest = OneTimeWorkRequestBuilder<SyncWorkManager>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .build()

        WorkManager.getInstance(context).enqueue(uploadWorkRequest)
    }

    internal suspend fun performUpload(
        replaceDamagedBackup: Boolean = false,
    ): SyncResult = withContext(dispatcherProvider.io) {
        mutex.withLock {
            var snapshot: File? = null
            try {
                val uploadSession = requireNotNull(pendingCloudChanges.sessionForEdit())
                retryDropboxConflicts {
                    snapshot?.delete()
                    snapshot = null
                    val uploadAccount = accountsRepository.getCurrentSyncAccount()
                    val result = downloadLocked(
                        expectedSession = uploadSession,
                    )
                    pendingCloudChanges.checkAccountSession(uploadSession)
                    when {
                        result is SyncResult.BackupNotFound -> feedSyncer.prepareInitialUpload()
                        result is SyncResult.BackupDamaged &&
                            replaceDamagedBackup &&
                            feedSyncer.canReplaceDamagedBackup() -> {
                            logger.w { "Replacing the damaged cloud backup with the data on this device" }
                            feedSyncer.prepareDamagedBackupReplacement(::deleteSyncDatabase)
                        }
                        result.isError() -> {
                            feedSyncMessageQueue.emitResult(result)
                            return@withLock result
                        }
                    }
                    if (uploadAccount == SyncAccounts.DROPBOX && result !is SyncResult.BackupNotFound) {
                        requireNotNull(dropboxRevision) { "Dropbox download did not return a revision" }
                    }
                    val pendingBatch = pendingCloudChanges.capturePendingChanges()
                    val uploadGeneration = settingsRepository.captureSyncUploadGeneration()
                    pendingCloudChanges.applyChangesToSyncDatabase(pendingBatch)
                    snapshot = File.createTempFile("cloud-upload-", ".db", File(databasePath()).parentFile)
                    feedSyncer.withClosedDatabase {
                        File(databasePath()).copyTo(requireNotNull(snapshot), overwrite = true)
                    }
                    pendingCloudChanges.checkAccountSession(uploadSession)
                    accountSpecificUpload(requireNotNull(snapshot), uploadAccount)
                    emitSuccessMessage()
                    pendingCloudChanges.markChangesAsUploaded(pendingBatch)
                    settingsRepository.acknowledgeSyncUpload(uploadGeneration)
                    return@withContext SyncResult.Success
                }
            } catch (e: GoogleDriveNeedsReAuthException) {
                logger.e("Google Drive needs re-authorization", e)
                SyncResult.GoogleDriveNeedReAuth()
            } catch (e: DropboxNeedsReAuthException) {
                logger.d("Dropbox needs re-authorization", e)
                feedSyncMessageQueue.emitResult(SyncResult.DropboxNeedReAuth())
                SyncResult.DropboxNeedReAuth()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.e("Upload failed", e)
                emitErrorMessage(SyncUploadError.DropboxUploadFailed)
                return@withLock SyncResult.General(SyncUploadError.DropboxUploadFailed)
            } finally {
                snapshot?.delete()
            }
        }
    }

    private suspend fun accountSpecificUpload(databaseFile: File, account: SyncAccounts) {
        when (account) {
            SyncAccounts.DROPBOX -> {
                restoreDropboxClient()
                val dropboxUploadParam = DropboxUploadParam(
                    path = "/${getDatabaseNameWithExtension()}",
                    file = databaseFile,
                    expectedRevision = dropboxRevision,
                )
                val result = dropboxDataSource.performUpload(dropboxUploadParam)
                if (result.isConflict) throw DropboxUploadConflictException()
                dropboxSettings.setLastUploadTimestamp(Clock.System.now().toEpochMilliseconds())
                logger.d { "Upload to Dropbox successfully" }
            }

            SyncAccounts.GOOGLE_DRIVE -> {
                val googleDriveUploadParam = GoogleDriveUploadParam(
                    fileName = getDatabaseNameWithExtension(),
                    file = databaseFile,
                )
                googleDriveDataSource.performUpload(googleDriveUploadParam)
                googleDriveSettings.setLastUploadTimestamp(Clock.System.now().toEpochMilliseconds())
                logger.d { "Upload to Google Drive successfully" }
            }

            SyncAccounts.LOCAL,
            SyncAccounts.ICLOUD,
            SyncAccounts.FRESH_RSS,
            SyncAccounts.MINIFLUX,
            SyncAccounts.BAZQUX,
            SyncAccounts.FEEDBIN,
            -> {
                // Do nothing
            }
        }
    }

    override suspend fun download(isFirstSync: Boolean): SyncResult = withContext(dispatcherProvider.io) {
        mutex.withLock { downloadLocked() }
    }

    private suspend fun downloadLocked(
        expectedSession: String? = null,
    ): SyncResult {
        var stagedFile: File? = null
        return try {
            dropboxRevision = null
            downloadSession = pendingCloudChanges.sessionForEdit()
            if (expectedSession != null) pendingCloudChanges.checkAccountSession(expectedSession)
            feedSyncer.resetDownloadedSnapshotState()
            stagedFile = File.createTempFile("cloud-download-", ".db", File(databasePath()).parentFile)
            accountSpecificDownload(stagedFile)
        } catch (_: CloudBackupNotFoundException) {
            SyncResult.BackupNotFound(syncDownloadErrorForAccount(accountsRepository.getCurrentSyncAccount()))
        } catch (e: DamagedSyncDatabaseException) {
            logger.e("Download failed", e)
            val account = accountsRepository.getCurrentSyncAccount()
            SyncResult.BackupDamaged(syncDownloadErrorForAccount(account), account)
        } catch (e: GoogleDriveNeedsReAuthException) {
            logger.e("Google Drive needs re-authorization", e)
            SyncResult.GoogleDriveNeedReAuth()
        } catch (e: DropboxNeedsReAuthException) {
            logger.d("Dropbox needs re-authorization", e)
            SyncResult.DropboxNeedReAuth()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.e("Download failed", e)
            SyncResult.General(syncDownloadErrorForAccount(accountsRepository.getCurrentSyncAccount()))
        } finally {
            stagedFile?.delete()
        }
    }

    private suspend fun accountSpecificDownload(stagedFile: File): SyncResult {
        return when (accountsRepository.getCurrentSyncAccount()) {
            SyncAccounts.DROPBOX -> {
                restoreDropboxClient()
                val dropboxDownloadParam = DropboxDownloadParam(
                    path = "/${getDatabaseNameWithExtension()}",
                    outputStream = FileOutputStream(stagedFile),
                )
                val result = dropboxDownloadParam.outputStream.use {
                    dropboxDataSource.performDownload(dropboxDownloadParam)
                }
                dropboxRevision = result.revision
                installDownloadedFile(stagedFile)
                dropboxSettings.setLastDownloadTimestamp(Clock.System.now().toEpochMilliseconds())
                logger.d { "Download from Dropbox successfully" }
                SyncResult.Success
            }

            SyncAccounts.GOOGLE_DRIVE -> {
                val googleDriveDownloadParam = GoogleDriveDownloadParam(
                    fileName = getDatabaseNameWithExtension(),
                    outputStream = FileOutputStream(stagedFile),
                )
                googleDriveDownloadParam.outputStream.use {
                    googleDriveDataSource.performDownload(googleDriveDownloadParam)
                }
                installDownloadedFile(stagedFile)
                googleDriveSettings.setLastDownloadTimestamp(Clock.System.now().toEpochMilliseconds())
                logger.d { "Download from Google Drive successfully" }
                SyncResult.Success
            }

            SyncAccounts.LOCAL,
            SyncAccounts.ICLOUD,
            SyncAccounts.FRESH_RSS,
            SyncAccounts.MINIFLUX,
            SyncAccounts.BAZQUX,
            SyncAccounts.FEEDBIN,
            -> {
                SyncResult.Success
            }
        }
    }

    override suspend fun syncFeedSources(): SyncResult = withContext(dispatcherProvider.io) {
        mutex.withLock {
            try {
                feedSyncer.syncFeedSourceCategory(downloadSession)
                feedSyncer.syncFeedSource()
                SyncResult.Success
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.e("Sync feed sources failed", e)
                SyncResult.General(SyncFeedError.FeedSourcesSyncFailed)
            }
        }
    }

    override suspend fun syncFeedItems(): SyncResult = withContext(dispatcherProvider.io) {
        mutex.withLock {
            try {
                feedSyncer.syncFeedItem(downloadSession)
                SyncResult.Success
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.e("Sync feed items failed", e)
                SyncResult.General(SyncFeedError.FeedItemsSyncFailed)
            }
        }
    }

    private suspend fun installDownloadedFile(stagedFile: File) {
        prepareSyncDatabaseFile(context, stagedFile)
        feedSyncer.withClosedDatabase {
            pendingCloudChanges.withAccountSession(downloadSession) {
                Files.move(
                    stagedFile.toPath(),
                    File(databasePath()).toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
            }
        }
    }

    private fun deleteSyncDatabase() {
        SQLiteDatabase.deleteDatabase(File(databasePath()))
    }

    private fun databasePath(): String = syncDatabaseFileProvider.databaseFile.toString()

    private suspend fun restoreDropboxClient() {
        if (!dropboxDataSource.isClientSet()) {
            val stringCredentials = dropboxSettings.getDropboxData()
            if (!stringCredentials.isNullOrEmpty()) {
                dropboxDataSource.restoreAuth(DropboxStringCredentials(stringCredentials))
            }

            if (!dropboxDataSource.isClientSet()) {
                logger.e { "Dropbox client is null" }
                emitErrorMessage(SyncUploadError.DropboxClientRestoreError)
            }
        }
    }

    private fun getDatabaseNameWithExtension(): String = syncDatabaseFileProvider.remoteFileName

    private suspend fun emitErrorMessage(errorCode: ErrorCode) =
        feedSyncMessageQueue.emitResult(SyncResult.General(errorCode))

    private suspend fun emitSuccessMessage() =
        feedSyncMessageQueue.emitResult(SyncResult.Success)
}

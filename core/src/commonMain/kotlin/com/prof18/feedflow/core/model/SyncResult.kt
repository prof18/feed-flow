package com.prof18.feedflow.core.model

sealed interface SyncResult {
    data object Success : SyncResult

    sealed interface Error : SyncResult {
        val errorCode: ErrorCode
    }

    data class General(override val errorCode: ErrorCode) : Error
    data class BackupNotFound(override val errorCode: ErrorCode) : Error
    data class BackupDamaged(
        override val errorCode: ErrorCode,
        val account: SyncAccounts,
    ) : Error
    data class ICloudNotAvailable(override val errorCode: ErrorCode) : Error
    data class GoogleDriveNeedReAuth(
        override val errorCode: ErrorCode = SyncDownloadError.GoogleDriveNeedsReAuth,
    ) : Error
    data class DropboxNeedReAuth(
        override val errorCode: ErrorCode = SyncDownloadError.DropboxNeedsReAuth,
    ) : Error

    fun isError(): Boolean = this is Error
    fun isSuccess(): Boolean = this is Success
}

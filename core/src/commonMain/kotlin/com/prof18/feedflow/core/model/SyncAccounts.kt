package com.prof18.feedflow.core.model

enum class SyncAccounts {
    DROPBOX,
    GOOGLE_DRIVE,
    LOCAL,
    ICLOUD,
    FRESH_RSS,
    MINIFLUX,
    BAZQUX,
    FEEDBIN,
}

fun SyncAccounts.isBackupProvider(): Boolean =
    this == SyncAccounts.DROPBOX || this == SyncAccounts.GOOGLE_DRIVE || this == SyncAccounts.ICLOUD

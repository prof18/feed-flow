package com.prof18.feedflow.shared.domain.feedsync

import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.core.model.SyncDownloadError
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals

class FeedSyncJvmWorkerTest {

    @Test
    fun `syncDownloadErrorForAccount returns Google Drive error for Google Drive account`() {
        val error = syncDownloadErrorForAccount(SyncAccounts.GOOGLE_DRIVE)

        assertEquals(SyncDownloadError.GoogleDriveDownloadFailed, error)
    }

    @Test
    fun `syncDownloadErrorForAccount returns iCloud error for iCloud account`() {
        val error = syncDownloadErrorForAccount(SyncAccounts.ICLOUD)

        assertEquals(SyncDownloadError.ICloudDownloadFailed, error)
    }

    @Test
    fun `syncDownloadErrorForAccount returns Dropbox error for Dropbox account`() {
        val error = syncDownloadErrorForAccount(SyncAccounts.DROPBOX)

        assertEquals(SyncDownloadError.DropboxDownloadFailed, error)
    }

    @Test
    fun `deleteStaleUploadSnapshots removes only upload snapshots`() {
        val dir = createTempDirectory("feedflow-sync").toFile()
        try {
            val names = listOf("cloud-upload-1.db", "cloud-upload-x.db", "feedflow.db", "cloud-upload-1.txt")
            names.forEach { File(dir, it).writeText("fixture") }

            deleteStaleUploadSnapshots(dir)

            assertEquals(listOf("cloud-upload-1.txt", "feedflow.db"), dir.list()?.sorted())
        } finally {
            dir.deleteRecursively()
        }
    }
}

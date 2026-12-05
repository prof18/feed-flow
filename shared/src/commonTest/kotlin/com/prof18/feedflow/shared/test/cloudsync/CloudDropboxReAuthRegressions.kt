package com.prof18.feedflow.shared.test.cloudsync

import com.prof18.feedflow.core.model.SyncResult
import com.prof18.feedflow.core.utils.FeedSyncMessageQueue
import com.prof18.feedflow.feedsync.dropbox.DropboxNeedsReAuthException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal suspend fun runDropboxReAuthRegression() = coroutineScope {
    val store = CloudStore()
    val device = createCloudDevice(CloudProvider.DROPBOX, store, "reauth-device")
    val queue = device.application.koin.get<FeedSyncMessageQueue>()
    val outcomes = mutableListOf<SyncResult>()
    val userMessages = mutableListOf<SyncResult>()
    val collectors = listOf(
        launch(start = CoroutineStart.UNDISPATCHED) { queue.messageQueue.collect { outcomes.add(it) } },
        launch(start = CoroutineStart.UNDISPATCHED) { queue.userMessages.collect { userMessages.add(it) } },
    )
    try {
        device.seed()
        device.repository.firstSync()
        store.propagate("reauth-device")
        val remote = store.snapshot().single().bytes

        store.downloadFailure = DropboxNeedsReAuthException()
        device.refresh()
        assertEquals(listOf<SyncResult>(SyncResult.DropboxNeedReAuth()), userMessages)

        device.bookmark("article-one", true)
        device.backup()
        assertTrue(device.settings.getIsSyncUploadRequired())
        assertEquals(1, userMessages.size, "Re-link request must be shown once: $userMessages")

        store.downloadFailure = null
        store.uploadFailure = DropboxNeedsReAuthException()
        outcomes.clear()
        device.backup()
        assertTrue(SyncResult.DropboxNeedReAuth() in outcomes, "Rejected upload not reported: $outcomes")
        assertTrue(device.settings.getIsSyncUploadRequired())
        assertContentEquals(remote, store.snapshot().single().bytes)

        store.uploadFailure = null
        device.backup()
        assertFalse(device.settings.getIsSyncUploadRequired())
        assertEquals(1, userMessages.size, "Re-link request must be shown once: $userMessages")
    } finally {
        collectors.forEach { it.cancel() }
        device.close()
    }
}

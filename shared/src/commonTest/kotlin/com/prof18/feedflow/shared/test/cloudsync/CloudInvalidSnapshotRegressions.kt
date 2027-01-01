package com.prof18.feedflow.shared.test.cloudsync

import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.core.model.SyncResult
import com.prof18.feedflow.core.utils.FeedSyncMessageQueue
import com.prof18.feedflow.shared.test.insertFeedSourceWithCategory
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal suspend fun runCloudInvalidSnapshotRegressions(provider: CloudProvider) = coroutineScope {
    val store = CloudStore()
    val device1 = createCloudDevice(provider, store, "validation-device1")
    val device2 = createCloudDevice(provider, store, "validation-device2")
    val outcomes = mutableListOf<SyncResult>()
    val collector = launch(start = CoroutineStart.UNDISPATCHED) {
        device2.application.koin.get<FeedSyncMessageQueue>().messageQueue.collect { outcomes.add(it) }
    }
    try {
        device1.seed()
        device1.read("article-one", true)
        device1.backup()
        store.propagate("validation-device1")
        device2.refresh()
        val expectedMain = device2.flags()
        val expectedSync = device2.syncDatabase.getAllFeedItems()
        val validBytes = store.snapshot().single().bytes
        val futureVersion = validBytes.copyOf().apply { this[SQLITE_VERSION_LOW_BYTE] = 2 }
        val invalidSnapshots = listOf(
            byteArrayOf(),
            "not a SQLite database".encodeToByteArray(),
            validBytes.copyOf(SQLITE_HEADER_SIZE),
            futureVersion,
        )
        for (bytes in invalidSnapshots) {
            outcomes.clear()
            store.downloadedBytes = bytes
            device2.repository.syncFeedSources()
            device2.repository.syncFeedItems()
            assertTrue(outcomes.isNotEmpty())
            assertTrue(outcomes.all { it.isError() }, "Invalid download reported success: $outcomes")
            assertEquals(expectedMain, device2.flags())
            assertEquals(expectedSync, device2.syncDatabase.getAllFeedItems(), "The last good sync DB must survive")
        }
        // A complete legacy version-zero snapshot is normalized without discarding its rows.
        store.downloadedBytes = validBytes.copyOf().apply { this[SQLITE_VERSION_LOW_BYTE] = 0 }
        device2.refresh()
        assertEquals(expectedMain, device2.flags())
        assertEquals(expectedSync, device2.syncDatabase.getAllFeedItems())
    } finally {
        collector.cancel()
        try {
            device1.close()
        } finally {
            device2.close()
        }
    }
}

internal suspend fun runCloudDamagedBackupRegression(provider: CloudProvider) = coroutineScope {
    val store = CloudStore()
    val device1 = createCloudDevice(provider, store, "damaged-device1")
    val device2 = createCloudDevice(provider, store, "damaged-device2")
    val emptyDevice = createCloudDevice(provider, store, "damaged-empty-device")
    val userMessages = mutableListOf<SyncResult>()
    val collector = launch(start = CoroutineStart.UNDISPATCHED) {
        device2.application.koin.get<FeedSyncMessageQueue>().userMessages.collect { userMessages.add(it) }
    }
    try {
        device1.seed()
        device1.read("article-one", true)
        device1.backup()
        store.propagate("damaged-device1")
        device2.refresh()

        // Only in the app database: neither the last downloaded snapshot nor the pending changes have it.
        device1.database.insertFeedSourceWithCategory(appOnlySource)
        val damagedBackup = store.damageBackup()
        device2.refresh()
        device2.refresh()
        assertEquals(
            listOf(SyncAccounts.valueOf(provider.name)),
            userMessages.map { (it as? SyncResult.BackupDamaged)?.account },
            "The damaged backup must be reported once: $userMessages",
        )

        device1.bookmark("article-two", true)
        device1.refresh()
        device1.repository.performBackup()
        store.propagate("damaged-device1")
        assertContentEquals(damagedBackup, store.snapshot().single().bytes, "Automatic sync replaced the backup")
        assertTrue(device1.settings.getIsSyncUploadRequired())

        emptyDevice.backup()
        store.propagate("damaged-empty-device")
        assertContentEquals(damagedBackup, store.snapshot().single().bytes, "An empty device replaced the backup")

        device1.backup()
        store.propagate("damaged-device1")
        assertFalse(device1.settings.getIsSyncUploadRequired(), "Back up now didn't replace the damaged backup")
        device2.refresh()
        assertEquals(mapOf("article-one" to (true to false), "article-two" to (false to true)), device2.flags())
        assertEquals(
            setOf(CloudDevice.source.id, appOnlySource.id),
            device2.database.getFeedSources().map { it.id }.toSet(),
        )
        assertEquals(1, userMessages.size, "The repaired backup was reported: $userMessages")

        store.damageBackup()
        device2.refresh()
        assertEquals(2, userMessages.size, "A backup damaged again must be reported again: $userMessages")
    } finally {
        collector.cancel()
        try {
            device1.close()
        } finally {
            try {
                device2.close()
            } finally {
                emptyDevice.close()
            }
        }
    }
}

private val appOnlySource = CloudDevice.source.copy(
    id = "app-only-source",
    url = "https://fixture.invalid/app-only.xml",
    title = "App only fixture",
)

/** Leaves a backup that opens but fails `PRAGMA integrity_check`: its second page reports a wrong free space. */
internal fun CloudStore.damageBackup(): ByteArray {
    val backup = snapshot().single()
    val pageSize = backup.bytes[SQLITE_PAGE_SIZE_HIGH_BYTE].toUByte().toInt() * 256
    val damaged = backup.bytes.copyOf().apply { this[pageSize + SQLITE_PAGE_FRAGMENTED_BYTES] = 1 }
    upload(backup.provider, backup.account, backup.name, damaged, deviceId = "damaging-device")
    propagate("damaging-device")
    return damaged
}

private const val SQLITE_PAGE_SIZE_HIGH_BYTE = 16
private const val SQLITE_PAGE_FRAGMENTED_BYTES = 7
private const val SQLITE_VERSION_LOW_BYTE = 63
private const val SQLITE_HEADER_SIZE = 100

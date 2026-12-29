package com.prof18.feedflow.shared.test.cloudsync

import com.prof18.feedflow.feedsync.database.data.SyncedDatabaseHelper
import com.prof18.feedflow.shared.test.KoinTestBase
import com.prof18.feedflow.shared.test.TestDispatcherProvider.testDispatcher
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.test.runTest
import platform.Foundation.NSData
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.writeToFile
import platform.posix.memcpy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class IosCloudDamagedBackupTest : KoinTestBase() {

    @Test
    fun `Back up now replaces a damaged backup when the local sync database is damaged too`() =
        runTest(testDispatcher) {
            val store = CloudStore()
            val device1 = createCloudDevice(CloudProvider.ICLOUD, store, "local-damage-device1")
            val device2 = createCloudDevice(CloudProvider.ICLOUD, store, "local-damage-device2")
            var relaunched: CloudDevice? = null
            try {
                device1.seed()
                device1.read("article-one", true)
                device1.backup()
                store.propagate("local-damage-device1")
                device1.close()
                store.damageBackup()
                damageFile("${device1.root}/${SyncedDatabaseHelper.SYNC_DATABASE_NAME_DEBUG}")

                val device = createCloudDevice(CloudProvider.ICLOUD, store, "local-damage-device1", device1.root)
                relaunched = device
                device.backup()
                store.propagate("local-damage-device1")

                device2.refresh()
                assertEquals(device.flags(), device2.flags())
                assertEquals(listOf(CloudDevice.source.id), device2.database.getFeedSources().map { it.id })
            } finally {
                try {
                    device1.close()
                } finally {
                    try {
                        device2.close()
                    } finally {
                        relaunched?.close()
                    }
                }
            }
        }

    // The header counts a free page that does not exist, so SQLite fails as soon as it needs a new page.
    private fun damageFile(path: String) {
        val data = assertNotNull(NSData.dataWithContentsOfFile(path))
        val bytes = ByteArray(data.length.toInt())
        bytes.usePinned { memcpy(it.addressOf(0), data.bytes, data.length) }
        bytes[SQLITE_FREE_PAGE_COUNT_LOW_BYTE] = 1
        bytes.usePinned { pinned ->
            NSData.create(bytes = pinned.addressOf(0), length = bytes.size.toULong()).writeToFile(path, true)
        }
    }

    private companion object {
        const val SQLITE_FREE_PAGE_COUNT_LOW_BYTE = 39
    }
}

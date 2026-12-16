package com.prof18.feedflow.shared.domain.feedsync

import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.utils.DispatcherProvider
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.feedsync.dropbox.DropboxSettings
import com.prof18.feedflow.shared.data.SettingsRepository
import com.prof18.feedflow.shared.domain.feed.FeedActionsRepository
import com.prof18.feedflow.shared.test.KoinTestBase
import com.prof18.feedflow.shared.test.testLogger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.koin.core.module.Module
import org.koin.dsl.module
import org.koin.test.inject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class CloudSessionMainThreadTest : KoinTestBase() {

    private val mainThread = Executors.newSingleThreadExecutor()
    private val mainThreadRef = mainThread.submit<Thread> { Thread.currentThread() }.get()
    private val feedActionsRepository: FeedActionsRepository by inject()
    private val feedSyncRepository: FeedSyncRepository by inject()
    private val settingsRepository: SettingsRepository by inject()
    private val dropboxSettings: DropboxSettings by inject()
    private val accountsRepository: AccountsRepository by inject()

    override fun getTestModules(): List<Module> = super.getTestModules() + module {
        single { SettingsRepository(settings = get(), isMainThread = { Thread.currentThread() == mainThreadRef }) }
        factory<DispatcherProvider> {
            object : DispatcherProvider {
                override val main: CoroutineDispatcher = mainThread.asCoroutineDispatcher()
                override val default: CoroutineDispatcher = Dispatchers.Default
                override val io: CoroutineDispatcher = Dispatchers.IO
            }
        }
        single {
            DatabaseHelper(
                sqlDriver = get(),
                backgroundDispatcher = Dispatchers.IO.limitedParallelism(1),
                logger = testLogger,
                liveQueryGate = get(),
            )
        }
    }

    @AfterTest
    fun stopMainThread() {
        mainThread.shutdownNow()
    }

    @Test
    fun `marking articles as read keeps the main thread free during a cloud sync write`() {
        dropboxSettings.setDropboxData("test-credentials")

        assertMainThreadStaysFreeDuringSyncWrite {
            feedActionsRepository.markAsRead(hashSetOf(FeedItemId("item-1")))
        }
    }

    @Test
    fun `committing a local edit keeps the main thread free during a cloud sync write`() {
        dropboxSettings.setDropboxData("test-credentials")
        val session = runBlocking { feedSyncRepository.cloudSessionForEdit() }

        assertMainThreadStaysFreeDuringSyncWrite {
            feedSyncRepository.localEditCommitted(session)
        }
        assertTrue(settingsRepository.getIsSyncUploadRequired())
    }

    @Test
    fun `queueing a backup keeps the main thread free during a cloud sync write`() {
        dropboxSettings.setDropboxData("test-credentials")

        assertMainThreadStaysFreeDuringSyncWrite {
            feedSyncRepository.enqueueBackup()
        }
    }

    @Test
    fun `signing in keeps the main thread free during a cloud sync write`() {
        dropboxSettings.setDropboxData("test-credentials")

        assertMainThreadStaysFreeDuringSyncWrite {
            accountsRepository.setDropboxAccount()
        }
    }

    @Test
    fun `signing out keeps the main thread free during a cloud sync write`() {
        dropboxSettings.setDropboxData("test-credentials")

        assertMainThreadStaysFreeDuringSyncWrite {
            accountsRepository.clearAccount()
        }
    }

    @Test
    fun `taking the cloud sync lock on the main thread fails even when the lock is free`() {
        val failure = mainThread.submit<Throwable?> {
            runCatching { settingsRepository.getIsSyncUploadRequired() }.exceptionOrNull()
        }.get()

        assertIs<IllegalStateException>(failure)
    }

    private fun assertMainThreadStaysFreeDuringSyncWrite(edit: suspend () -> Unit) = runBlocking {
        val writeStarted = CountDownLatch(1)
        val finishWrite = CountDownLatch(1)
        val syncWriter = thread {
            settingsRepository.withCloudSession {
                writeStarted.countDown()
                finishWrite.await()
            }
        }
        try {
            assertTrue(writeStarted.await(5, TimeUnit.SECONDS))
            val editJob = launch(mainThread.asCoroutineDispatcher()) { edit() }
            val mainThreadRan = CountDownLatch(1)
            mainThread.execute { mainThreadRan.countDown() }

            val stayedFree = mainThreadRan.await(2, TimeUnit.SECONDS)
            finishWrite.countDown()
            withTimeout(5.seconds) { editJob.join() }

            assertTrue(stayedFree, "The main thread waited for the cloud sync write")
        } finally {
            finishWrite.countDown()
            syncWriter.join()
        }
    }
}

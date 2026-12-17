package com.prof18.feedflow.shared.presentation

import app.cash.sqldelight.db.SqlDriver
import app.cash.turbine.test
import com.prof18.feedflow.core.domain.DateFormatter
import com.prof18.feedflow.core.model.FeedRecoveryRecord
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.FeedSourceCacheInfo
import com.prof18.feedflow.core.model.RecoveryMode
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.shared.data.SettingsRepository
import com.prof18.feedflow.shared.domain.recovery.FeedChallenge
import com.prof18.feedflow.shared.domain.recovery.FeedRecoveryCoordinator
import com.prof18.feedflow.shared.domain.recovery.FeedRecoveryRepository
import com.prof18.feedflow.shared.domain.recovery.RecoveryUpdate
import com.prof18.feedflow.shared.test.KoinTestBase
import com.prof18.feedflow.shared.test.TestDispatcherProvider.testDispatcher
import com.prof18.feedflow.shared.test.fakes.FakeWebsiteSessionHttp
import com.prof18.feedflow.shared.test.generators.FeedSourceGenerator
import com.prof18.feedflow.shared.test.koin.RecoveryTestModules
import com.prof18.feedflow.shared.test.toParsedFeedSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.koin.core.module.Module
import org.koin.test.inject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FeedRefreshVerificationViewModelTest : KoinTestBase() {

    private val viewModel: FeedRefreshVerificationViewModel by inject()
    private val databaseHelper: DatabaseHelper by inject()
    private val sqlDriver: SqlDriver by inject()
    private val settingsRepository: SettingsRepository by inject()
    private val coordinator: FeedRecoveryCoordinator by inject()

    override fun getTestModules(): List<Module> =
        super.getTestModules() + RecoveryTestModules.enabled(FakeWebsiteSessionHttp(), null)

    @Test
    fun `persisted challenge is pending without opening the browser`() = runTest(testDispatcher) {
        val source = insertSource("pending")
        recordChallenge(source)

        viewModel.pending.test {
            runCurrent()
            val pending = expectMostRecentItem().single()
            assertEquals(source.id, pending.source.id)
            assertEquals(RecoveryMode.VerificationRequired, pending.record.mode)
            assertNull(coordinator.visibleState.value)
        }
    }

    @Test
    fun `pending verification waits for the server cooldown`() = runTest(testDispatcher) {
        val source = insertSource("cooldown")
        recordChallenge(source)
        val now = getKoin().get<DateFormatter>().currentTimeMillis()
        databaseHelper.updateFeedSourcesCacheInfo(
            listOf(FeedSourceCacheInfo(source.id, null, null, null, null, now + 60_000)),
        )

        viewModel.pending.test {
            runCurrent()
            assertTrue(expectMostRecentItem().isEmpty())
            advanceTimeBy(60_000)
            runCurrent()
            assertEquals(source.id, awaitItem().single().source.id)
        }
    }

    @Test
    fun `a new server cooldown withdraws a pending verification`() = runTest(testDispatcher) {
        val source = insertSource("challenged-again")
        recordChallenge(source)

        viewModel.pending.test {
            runCurrent()
            assertEquals(source.id, expectMostRecentItem().single().source.id)

            val now = getKoin().get<DateFormatter>().currentTimeMillis()
            databaseHelper.updateFeedSourcesCacheInfo(
                listOf(FeedSourceCacheInfo(source.id, null, null, null, null, now + 60_000)),
            )
            recordChallenge(source)
            runCurrent()
            assertTrue(viewModel.pending.value.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `challenge from another account epoch is never listed`() = runTest(testDispatcher) {
        val source = insertSource("old-account")
        recordChallenge(source)
        settingsRepository.rotateCloudSyncSession()

        viewModel.pending.test {
            runCurrent()
            assertTrue(expectMostRecentItem().isEmpty())
        }
    }

    @Test
    fun `challenge for a replaced subscription url is filtered out`() = runTest(testDispatcher) {
        val source = insertSource("changed-url")
        recordChallenge(source)
        sqlDriver.execute(null, "UPDATE feed_source SET url = ? WHERE url_hash = ?", 2) {
            bindString(0, "https://example.test/changed/feed.xml")
            bindString(1, source.id)
        }

        viewModel.pending.test {
            runCurrent()
            assertTrue(expectMostRecentItem().isEmpty())
        }
    }

    @Test
    fun `feeds of one website share one pending verification that names them all`() = runTest(testDispatcher) {
        recordChallenge(insertSource("first"))
        recordChallenge(insertSource("second"))
        recordChallenge(insertSource("other"), origin = OTHER_ORIGIN)

        viewModel.pending.test {
            runCurrent()
            assertEquals(
                listOf(ORIGIN to listOf("first", "second"), OTHER_ORIGIN to listOf("other")),
                expectMostRecentItem().map { it.record.origin to it.feedTitles }.sortedBy { it.first },
            )
        }
    }

    @Test
    fun `dismissed website stays hidden for a new screen until the app restarts`() = runTest(testDispatcher) {
        recordChallenge(insertSource("first"))
        recordChallenge(insertSource("second"))
        val other = insertSource("other")
        recordChallenge(other, origin = OTHER_ORIGIN)

        viewModel.pending.test {
            runCurrent()
            viewModel.dismiss(expectMostRecentItem().first { it.record.origin == ORIGIN })
            runCurrent()
            assertEquals(listOf(other.id), expectMostRecentItem().map { it.source.id })
        }
        val newScreenViewModel = FeedRefreshVerificationViewModel(
            feedSources = { databaseHelper.getFeedSourcesFlow() },
            recoveryRepository = getKoin().get(),
            coordinator = coordinator,
            recoveryService = getKoin().get(),
            databaseHelper = databaseHelper,
            dateFormatter = getKoin().get(),
        )
        newScreenViewModel.pending.test {
            runCurrent()
            assertEquals(listOf(other.id), expectMostRecentItem().map { it.source.id })
        }
    }

    @Test
    fun `a verified website that is challenged again is pending after a dismissal`() = runTest(testDispatcher) {
        val first = insertSource("first")
        val second = insertSource("second")
        recordChallenge(first)

        viewModel.pending.test {
            runCurrent()
            viewModel.dismiss(expectMostRecentItem().single())
            runCurrent()
            assertTrue(expectMostRecentItem().isEmpty())

            challengeApproved(first)
            runCurrent()
            val pendingAgain = expectMostRecentItem().single()
            assertEquals(first.id, pendingAgain.source.id)

            viewModel.dismiss(pendingAgain)
            runCurrent()
            challengeApproved(second)
            runCurrent()
            assertTrue(expectMostRecentItem().isEmpty())
        }
    }

    @Test
    fun `a check from a previous account does not open the browser`() = runTest(testDispatcher) {
        recordChallenge(insertSource("old-account"))

        viewModel.pending.test {
            runCurrent()
            val pending = expectMostRecentItem().single()
            settingsRepository.rotateCloudSyncSession()
            viewModel.verify(pending)
            runCurrent()
            assertNull(coordinator.visibleState.value)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `cancelling the browser keeps the record and hides the prompt`() = runTest(testDispatcher) {
        val source = insertSource("cancel")
        recordChallenge(source)

        viewModel.pending.test {
            runCurrent()
            val pending = expectMostRecentItem().single()
            viewModel.verify(pending)
            runCurrent()
            assertNotNull(coordinator.visibleState.value)

            viewModel.cancel()
            advanceUntilIdle()

            assertNull(coordinator.visibleState.value)
            assertFalse(viewModel.isRecovering.value)
            assertEquals(RecoveryMode.VerificationRequired, databaseHelper.recoveryRecords(epoch).single().mode)
            assertTrue(expectMostRecentItem().isEmpty())
        }
    }

    @Test
    fun `without records the feed sources are never subscribed`() = runTest(testDispatcher) {
        var subscriptions = 0
        val sources = MutableStateFlow(emptyList<FeedSource>()).onSubscription { subscriptions++ }
        val countingViewModel = FeedRefreshVerificationViewModel(
            feedSources = { sources },
            recoveryRepository = getKoin().get(),
            coordinator = coordinator,
            recoveryService = getKoin().get(),
            databaseHelper = databaseHelper,
            dateFormatter = getKoin().get(),
        )

        countingViewModel.pending.test {
            runCurrent()
            assertTrue(expectMostRecentItem().isEmpty())
            assertEquals(0, subscriptions)
        }
    }

    @Test
    fun `with a record the feed sources are subscribed`() = runTest(testDispatcher) {
        val source = insertSource("counted")
        recordChallenge(source)
        var subscriptions = 0
        val sources = MutableStateFlow(listOf(source)).onSubscription { subscriptions++ }
        val countingViewModel = FeedRefreshVerificationViewModel(
            feedSources = { sources },
            recoveryRepository = getKoin().get(),
            coordinator = coordinator,
            recoveryService = getKoin().get(),
            databaseHelper = databaseHelper,
            dateFormatter = getKoin().get(),
        )

        countingViewModel.pending.test {
            runCurrent()
            assertEquals(source.id, expectMostRecentItem().single().source.id)
            assertTrue(subscriptions > 0)
        }
    }

    private val epoch: String get() = settingsRepository.cloudSyncSessionState.value

    private suspend fun insertSource(id: String): FeedSource {
        val source = FeedSourceGenerator.feedSource(id = id, title = id, url = "https://example.test/$id/feed.xml")
        databaseHelper.insertFeedSource(listOf(source.toParsedFeedSource()))
        return source
    }

    private suspend fun recordChallenge(source: FeedSource, origin: String = ORIGIN) {
        databaseHelper.upsertRecoveryRecord(record(source, origin)) { it() }
    }

    private suspend fun challengeApproved(source: FeedSource) {
        val approved = record(source, ORIGIN).copy(mode = RecoveryMode.SessionApproved, statusCode = null)
        databaseHelper.upsertRecoveryRecord(approved) { it() }
        val repository = getKoin().get<FeedRecoveryRepository>()
        repository.apply(
            RecoveryUpdate.RecordChallenge(
                source = source,
                challenge = FeedChallenge(source.url, source.url, 403, null),
                previous = approved,
            ),
            repository.issueTicket(),
        )
    }

    private fun record(source: FeedSource, origin: String) =
        FeedRecoveryRecord(
            accountEpoch = epoch,
            sourceId = source.id,
            subscriptionUrl = source.url,
            effectiveUrl = source.url,
            origin = origin,
            mode = RecoveryMode.VerificationRequired,
            profileId = null,
            statusCode = 403,
            retryAfter = null,
        )

    private companion object {
        const val ORIGIN = "https://example.test:443"
        const val OTHER_ORIGIN = "https://other.test:443"
    }
}

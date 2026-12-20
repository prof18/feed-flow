package com.prof18.feedflow.shared.presentation

import app.cash.turbine.test
import com.prof18.feedflow.core.model.RecoveryMode
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.shared.data.SettingsRepository
import com.prof18.feedflow.shared.domain.feed.RssParserWrapper
import com.prof18.feedflow.shared.domain.feed.ScriptedRssParserWrapper
import com.prof18.feedflow.shared.domain.model.FeedEditedState
import com.prof18.feedflow.shared.domain.recovery.CapturedFeedParser
import com.prof18.feedflow.shared.domain.recovery.FeedRecoveryCoordinator
import com.prof18.feedflow.shared.domain.recovery.FeedRecoveryRepository
import com.prof18.feedflow.shared.domain.recovery.VerificationFailure
import com.prof18.feedflow.shared.test.KoinTestBase
import com.prof18.feedflow.shared.test.TestDispatcherProvider.testDispatcher
import com.prof18.feedflow.shared.test.fakes.FakeVerificationBrowser
import com.prof18.feedflow.shared.test.fakes.FakeWebsiteSessionHttp
import com.prof18.feedflow.shared.test.generators.FeedSourceGenerator
import com.prof18.feedflow.shared.test.generators.RssChannelGenerator
import com.prof18.feedflow.shared.test.generators.RssItemGenerator
import com.prof18.feedflow.shared.test.koin.RecoveryTestModules
import com.prof18.feedflow.shared.test.toParsedFeedSource
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.koin.core.module.Module
import org.koin.dsl.module
import org.koin.test.get
import org.koin.test.inject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class EditFeedViewModelRecoveryTest : KoinTestBase() {

    private val wrapper = ScriptedRssParserWrapper()
    private val channel = RssChannelGenerator.rssChannel(
        title = "Moved feed",
        link = "https://moved.test",
        items = listOf(RssItemGenerator.rssItem(link = "https://moved.test/post", pubDate = null, commentsUrl = null)),
    )
    private val databaseHelper: DatabaseHelper by inject()
    private val settingsRepository: SettingsRepository by inject()
    private var now = Clock.System.now()
    private var parsable = true

    override fun getTestModules(): List<Module> =
        super.getTestModules() +
            module { single<RssParserWrapper> { wrapper } } +
            RecoveryTestModules.enabled(FakeWebsiteSessionHttp(), channel) +
            module {
                single { CapturedFeedParser { if (parsable) channel else error("not a feed") } }
                single<Clock> {
                    object : Clock {
                        override fun now(): Instant = now
                    }
                }
            }

    @Test
    fun `a challenged edit is saved with an approved record after verification`() = runTest(testDispatcher) {
        val original = FeedSourceGenerator.feedSource(id = "edit", title = "Old", url = "https://old.test/rss.xml")
        databaseHelper.insertFeedSource(listOf(original.toParsedFeedSource()))
        FakeVerificationBrowser(get<FeedRecoveryCoordinator>(), get<FeedRecoveryRepository>()).start(backgroundScope)
        wrapper.challengeEverything(retryAfter = null)
        val viewModel: EditFeedViewModel = get()
        viewModel.loadFeedToEdit(original)
        advanceUntilIdle()
        viewModel.updateFeedUrlTextFieldValue(NEW_URL)
        advanceUntilIdle()

        viewModel.feedEditedState.test {
            viewModel.editFeed()
            assertEquals(FeedEditedState.Loading, awaitItem())
            assertIs<FeedEditedState.Error.FetchFailed>(awaitItem())
            assertTrue(viewModel.verificationRequiredState.value)

            viewModel.verifyWebsite()
            assertIs<FeedEditedState.FeedEdited>(awaitItem())
        }

        assertEquals(NEW_URL, databaseHelper.getFeedSource(original.id)?.url)
        val record = databaseHelper.recoveryRecord(settingsRepository.cloudSyncSessionState.value, original.id)
        assertEquals(RecoveryMode.SessionApproved, record?.mode)
    }

    @Test
    fun `a failed verification reports a verification failure instead of an invalid feed`() = runTest(testDispatcher) {
        val original = FeedSourceGenerator.feedSource(id = "edit", title = "Old", url = "https://old.test/rss.xml")
        databaseHelper.insertFeedSource(listOf(original.toParsedFeedSource()))
        FakeVerificationBrowser(get<FeedRecoveryCoordinator>(), get<FeedRecoveryRepository>()).start(backgroundScope)
        wrapper.challengeEverything(retryAfter = null)
        parsable = false
        val viewModel: EditFeedViewModel = get()
        viewModel.loadFeedToEdit(original)
        advanceUntilIdle()
        viewModel.updateFeedUrlTextFieldValue(NEW_URL)
        advanceUntilIdle()

        viewModel.feedEditedState.test {
            viewModel.editFeed()
            assertEquals(FeedEditedState.Loading, awaitItem())
            assertIs<FeedEditedState.Error.FetchFailed>(awaitItem())

            viewModel.verifyWebsite()
            assertEquals(FeedEditedState.Error.VerificationFailed(VerificationFailure.InvalidContent), awaitItem())
        }

        assertEquals(original.url, databaseHelper.getFeedSource(original.id)?.url)
    }

    @Test
    fun `verifying before the retry delay has passed offers the verification again`() = runTest(testDispatcher) {
        val original = FeedSourceGenerator.feedSource(id = "edit", title = "Old", url = "https://old.test/rss.xml")
        databaseHelper.insertFeedSource(listOf(original.toParsedFeedSource()))
        FakeVerificationBrowser(get<FeedRecoveryCoordinator>(), get<FeedRecoveryRepository>()).start(backgroundScope)
        wrapper.challengeEverything(retryAfter = "60")
        val viewModel: EditFeedViewModel = get()
        viewModel.loadFeedToEdit(original)
        advanceUntilIdle()
        viewModel.updateFeedUrlTextFieldValue(NEW_URL)
        advanceUntilIdle()

        viewModel.feedEditedState.test {
            viewModel.editFeed()
            assertEquals(FeedEditedState.Loading, awaitItem())
            val challenged = assertIs<FeedEditedState.Error.FetchFailed>(awaitItem())

            viewModel.verifyWebsite()
            val refused = assertIs<FeedEditedState.Error.FetchFailed>(awaitItem())
            assertEquals(challenged.verificationUrl, refused.verificationUrl)
            assertTrue(refused.verificationTooEarly)

            now += 61.seconds
            viewModel.verifyWebsite()
            assertIs<FeedEditedState.FeedEdited>(awaitItem())
        }
    }

    @Test
    fun `saving again after a cancelled verification keeps the first retry deadline`() = runTest(testDispatcher) {
        val original = FeedSourceGenerator.feedSource(id = "edit", title = "Old", url = "https://old.test/rss.xml")
        databaseHelper.insertFeedSource(listOf(original.toParsedFeedSource()))
        FakeVerificationBrowser(get<FeedRecoveryCoordinator>(), get<FeedRecoveryRepository>()).start(backgroundScope)
        wrapper.challengeEverything(retryAfter = "60")
        val viewModel: EditFeedViewModel = get()
        viewModel.loadFeedToEdit(original)
        advanceUntilIdle()
        viewModel.updateFeedUrlTextFieldValue(NEW_URL)
        advanceUntilIdle()

        viewModel.feedEditedState.test {
            viewModel.editFeed()
            assertEquals(FeedEditedState.Loading, awaitItem())
            assertIs<FeedEditedState.Error.FetchFailed>(awaitItem())
            viewModel.cancelRecovery()

            now += 61.seconds
            viewModel.updateFeedNameTextFieldValue("Renamed")
            assertEquals(FeedEditedState.Idle, awaitItem())
            viewModel.editFeed()
            assertEquals(FeedEditedState.Loading, awaitItem())
            assertIs<FeedEditedState.Error.FetchFailed>(awaitItem())
            assertTrue(viewModel.verificationRequiredState.value)

            viewModel.verifyWebsite()
            assertIs<FeedEditedState.FeedEdited>(awaitItem())
        }

        assertEquals("Renamed", databaseHelper.getFeedSource(original.id)?.title)
    }

    private companion object {
        const val NEW_URL = "https://moved.test/rss.xml"
    }
}

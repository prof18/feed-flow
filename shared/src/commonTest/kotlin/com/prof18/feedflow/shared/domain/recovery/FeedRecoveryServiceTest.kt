package com.prof18.feedflow.shared.domain.recovery

import com.prof18.feedflow.core.domain.DateFormatter
import com.prof18.feedflow.core.domain.HtmlParser
import com.prof18.feedflow.core.domain.ParsedFeedContent
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedOrder
import com.prof18.feedflow.core.model.FeedRecoveryRecord
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.FeedSourceCacheInfo
import com.prof18.feedflow.core.model.RecoveryMode
import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.feedsync.networkcore.NetworkSettings
import com.prof18.feedflow.shared.data.SettingsRepository
import com.prof18.feedflow.shared.test.KoinTestBase
import com.prof18.feedflow.shared.test.TestDispatcherProvider.testDispatcher
import com.prof18.feedflow.shared.test.fakes.FakeVerificationBrowser
import com.prof18.feedflow.shared.test.fakes.FakeWebsiteSessionHttp
import com.prof18.feedflow.shared.test.generators.FeedSourceGenerator
import com.prof18.feedflow.shared.test.generators.RssChannelGenerator
import com.prof18.feedflow.shared.test.generators.RssItemGenerator
import com.prof18.feedflow.shared.test.koin.RecoveryTestModules
import com.prof18.feedflow.shared.test.toParsedFeedSource
import com.prof18.rssparser.model.RssChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.koin.core.module.Module
import org.koin.dsl.module
import org.koin.test.inject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours

class FeedRecoveryServiceTest : KoinTestBase() {

    private var fixtureChannel: RssChannel? = channel(link = "https://recovery.test/post")

    private val service: FeedRecoveryService by inject()
    private val coordinator: FeedRecoveryCoordinator by inject()
    private val recoveryRepository: FeedRecoveryRepository by inject()
    private val databaseHelper: DatabaseHelper by inject()
    private val settingsRepository: SettingsRepository by inject()
    private val networkSettings: NetworkSettings by inject()
    private val dateFormatter: DateFormatter by inject()

    private val browser by lazy { FakeVerificationBrowser(coordinator, recoveryRepository) }

    private var faviconUrl: String? = null

    override fun getTestModules(): List<Module> =
        super.getTestModules() +
            RecoveryTestModules.enabled(FakeWebsiteSessionHttp(), channel = null) +
            module {
                single { CapturedFeedParser { fixtureChannel ?: error("Invalid feed") } }
                single<HtmlParser> {
                    object : HtmlParser {
                        override fun getTextFromHTML(html: String): String? = null
                        override fun getFaviconUrl(html: String): String? = faviconUrl
                        override fun getRssUrl(html: String): String? = null
                        override fun parseFeedContent(html: String, baseUrl: String?): ParsedFeedContent =
                            ParsedFeedContent(text = null, commentsUrl = null)
                    }
                }
            }

    @Test
    fun `verified add saves the feed its items and an approved record`() = runTest(testDispatcher) {
        val saved = recover(addRequest())

        assertEquals(FEED_URL, saved.url)
        assertNotNull(databaseHelper.getFeedSource(saved.id))
        assertTrue(databaseHelper.hasFeedItems())
        val record = assertNotNull(recoveryRepository.records(epoch)[saved.id])
        assertEquals(RecoveryMode.SessionApproved, record.mode)
        assertNotNull(record.profileId)
    }

    @Test
    fun `verified add accepts relative item links`() = runTest(testDispatcher) {
        fixtureChannel = channel(link = "/post/1")

        val saved = recover(addRequest())

        assertEquals(1, timelineItems().count { it.feed_source_id == saved.id })
    }

    @Test
    fun `verified refresh keeps the user title`() = runTest(testDispatcher) {
        val source = FeedSourceGenerator.feedSource(id = "existing", title = "My title", url = FEED_URL)
        databaseHelper.insertFeedSource(listOf(source.toParsedFeedSource()))
        val record = FeedRecoveryRecord(
            accountEpoch = epoch,
            sourceId = source.id,
            subscriptionUrl = source.url,
            effectiveUrl = source.url,
            origin = "https://recovery.test:443",
            mode = RecoveryMode.VerificationRequired,
            profileId = null,
            statusCode = 403,
            retryAfter = null,
        )

        recover(FeedRecoveryRequest.Refresh(source, record))

        assertEquals("My title", databaseHelper.getFeedSource(source.id)?.title)
        assertEquals(RecoveryMode.SessionApproved, recoveryRepository.records(epoch).getValue(source.id).mode)
    }

    @Test
    fun `remote sync account is unsupported without a browser`() = runTest(testDispatcher) {
        networkSettings.setSyncAccountType(SyncAccounts.FRESH_RSS)
        networkSettings.setSyncUrl("https://freshrss.test")
        networkSettings.setSyncPwd("password")
        browser.start(backgroundScope)

        val error = assertFailsWith<WebsiteVerificationFailure> {
            service.recover(addRequest(), recoveryRepository.issueTicket())
        }

        assertEquals(VerificationFailure.Unsupported, error.reason)
        assertTrue(browser.shownRequests.isEmpty())
    }

    @Test
    fun `future retry after is access denied without a browser`() = runTest(testDispatcher) {
        browser.start(backgroundScope)

        val error = assertFailsWith<WebsiteVerificationFailure> {
            service.recover(
                addRequest(blockedUntil = dateFormatter.currentTimeMillis() + 1.hours.inWholeMilliseconds),
                recoveryRepository.issueTicket(),
            )
        }

        assertEquals(VerificationFailure.AccessDenied, error.reason)
        assertTrue(browser.shownRequests.isEmpty())
    }

    @Test
    fun `verified refresh opens the browser once the retry deadline has passed`() = runTest(testDispatcher) {
        val source = challengedSource(backoffTimestamp = dateFormatter.currentTimeMillis() - 1)
        browser.start(backgroundScope)

        val result = runCatching { service.recover(refreshRequest(source), recoveryRepository.issueTicket()) }

        assertEquals(source.id, result.getOrNull()?.id, "Verification failed with ${result.exceptionOrNull()}")
        assertEquals(1, browser.shownRequests.size)
    }

    @Test
    fun `refresh before the retry deadline is access denied without a browser`() = runTest(testDispatcher) {
        val source = challengedSource(
            backoffTimestamp = dateFormatter.currentTimeMillis() + 1.hours.inWholeMilliseconds,
        )
        browser.start(backgroundScope)

        val error = assertFailsWith<WebsiteVerificationFailure> {
            service.recover(refreshRequest(source), recoveryRepository.issueTicket())
        }

        assertEquals(VerificationFailure.AccessDenied, error.reason)
        assertTrue(browser.shownRequests.isEmpty())
    }

    @Test
    fun `an edit ignores the retry deadline of the replaced url`() = runTest(testDispatcher) {
        val original = challengedSource(
            backoffTimestamp = dateFormatter.currentTimeMillis() + 1.hours.inWholeMilliseconds,
        )
        browser.start(backgroundScope)
        val request = FeedRecoveryRequest.Edit(
            original = original,
            replacement = original.copy(url = OTHER_FEED_URL),
            verificationUrl = OTHER_FEED_URL,
            blockedUntil = null,
        )

        val result = runCatching { service.recover(request, recoveryRepository.issueTicket()) }

        assertEquals(OTHER_FEED_URL, result.getOrNull()?.url, "Verification failed with ${result.exceptionOrNull()}")
    }

    @Test
    fun `account change while the browser is visible cancels and writes nothing`() = runTest(testDispatcher) {
        browser.respond = false
        browser.start(backgroundScope)
        val result = async { runCatching { service.recover(addRequest(), recoveryRepository.issueTicket()) } }
        runCurrent()
        assertEquals(1, browser.shownRequests.size)

        settingsRepository.rotateCloudSyncSession()
        runCurrent()

        assertTrue(result.await().exceptionOrNull() is CancellationException)
        assertTrue(databaseHelper.getFeedSources().isEmpty())
        assertTrue(databaseHelper.recoveryRecords(browser.shownRequests.single().accountEpoch).isEmpty())
    }

    @Test
    fun `invalid captured bytes are invalid content and write nothing`() = runTest(testDispatcher) {
        fixtureChannel = null

        val error = assertFailsWith<WebsiteVerificationFailure> { recover(addRequest()) }

        assertEquals(VerificationFailure.InvalidContent, error.reason)
        assertTrue(databaseHelper.getFeedSources().isEmpty())
        assertTrue(recoveryRepository.records(epoch).isEmpty())
    }

    @Test
    fun `a second recovery from a domain gets the favicon the site serves now`() = runTest(testDispatcher) {
        browser.start(backgroundScope)
        faviconUrl = "/build/aaaa/favicon.png"
        val first = service.recover(addRequest(), recoveryRepository.issueTicket())

        // The site redeploys between the two recoveries.
        faviconUrl = "/build/bbbb/favicon.png"
        val second = service.recover(
            addRequest(subscriptionUrl = OTHER_FEED_URL),
            recoveryRepository.issueTicket(),
        )

        assertEquals(
            expected = "https://recovery.test/build/aaaa/favicon.png",
            actual = databaseHelper.getFeedSource(first.id)?.logoUrl,
        )
        assertEquals(
            expected = "https://recovery.test/build/bbbb/favicon.png",
            actual = databaseHelper.getFeedSource(second.id)?.logoUrl,
        )
    }

    private suspend fun TestScope.recover(request: FeedRecoveryRequest): FeedSource {
        browser.start(backgroundScope)
        return service.recover(request, recoveryRepository.issueTicket())
    }

    private suspend fun challengedSource(backoffTimestamp: Long): FeedSource {
        val source = FeedSourceGenerator.feedSource(id = "existing", title = "My title", url = FEED_URL)
        databaseHelper.insertFeedSource(listOf(source.toParsedFeedSource()))
        databaseHelper.updateFeedSourcesCacheInfo(
            listOf(
                FeedSourceCacheInfo(
                    feedSourceId = source.id,
                    etag = null,
                    lastModified = null,
                    validatorsTimestamp = null,
                    nextFetchTimestamp = null,
                    backoffTimestamp = backoffTimestamp,
                    userAgentTier = null,
                ),
            ),
        )
        return source
    }

    private fun refreshRequest(source: FeedSource) = FeedRecoveryRequest.Refresh(
        source = source,
        record = FeedRecoveryRecord(
            accountEpoch = epoch,
            sourceId = source.id,
            subscriptionUrl = source.url,
            effectiveUrl = source.url,
            origin = "https://recovery.test:443",
            mode = RecoveryMode.VerificationRequired,
            profileId = null,
            statusCode = 403,
            retryAfter = "60",
        ),
    )

    private val epoch: String get() = settingsRepository.cloudSyncSessionState.value

    private suspend fun timelineItems() = databaseHelper.getFeedItems(
        feedFilter = FeedFilter.Timeline,
        pageSize = 50,
        showReadItems = true,
        sortOrder = FeedOrder.NEWEST_FIRST,
    )

    private fun addRequest(
        blockedUntil: Long? = null,
        subscriptionUrl: String = FEED_URL,
    ) = FeedRecoveryRequest.Add(
        subscriptionUrl = subscriptionUrl,
        verificationUrl = subscriptionUrl,
        blockedUntil = blockedUntil,
        category = null,
        notificationsEnabled = false,
    )

    private fun channel(link: String) = RssChannelGenerator.rssChannel(
        title = "Recovered feed",
        link = "https://recovery.test",
        items = listOf(
            RssItemGenerator.rssItem(guid = "item", title = "Item", link = link, pubDate = null, commentsUrl = null),
        ),
    )

    private companion object {
        const val FEED_URL = "https://recovery.test/feed.xml"
        const val OTHER_FEED_URL = "https://recovery.test/other/feed.xml"
    }
}

package com.prof18.feedflow.shared.domain.feed

import com.prof18.feedflow.core.model.ArticleOpenMode
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedOrder
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.feedsync.networkcore.NetworkSettings
import com.prof18.feedflow.feedsync.test.di.getFeedSyncTestModules
import com.prof18.feedflow.feedsync.test.greader.configureFreshRssMocks
import com.prof18.feedflow.shared.test.toParsedFeedSource
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.koin.core.module.Module
import org.koin.test.inject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The reading list is fetched with `ot=<last sync>`, so unread articles older than the cursor
 * (for example from a feed that was hidden on the server) only reach FeedFlow by ID.
 */
class FeedFetcherRepositoryFreshRssBackfillTest : FeedFetcherRepositoryTestBase() {

    private val feedFetcherRepository: FeedFetcherRepository by inject()
    private val databaseHelper: DatabaseHelper by inject()

    override fun getTestModules(): List<Module> =
        super.getTestModules() + getFeedSyncTestModules(
            gReaderProvider = SyncAccounts.FRESH_RSS,
            gReaderBaseURL = "https://freshrss.example.com/api/greader.php/",
            gReaderConfig = {
                // First match wins: these override the default FreshRSS fixtures.
                addMockResponse(
                    urlPattern = "/reader/api/0/stream/contents/user/-/state/com.google/reading-list",
                    responseContent = """{"items":[]}""",
                )
                addMockResponse(
                    urlPattern = "/reader/api/0/stream/contents/user/-/state/com.google/starred",
                    responseContent = """{"items":[]}""",
                )
                addMockResponse(
                    urlPattern = "/reader/api/0/stream/items/ids",
                    responseContent = """{"itemRefs":[{"id":"10"},{"id":"11"},{"id":"12"}]}""",
                )
                addMockResponse(
                    urlPattern = "/reader/api/0/stream/items/contents",
                    method = "POST",
                    responseContent = BACKFILL_CONTENTS,
                )
                configureFreshRssMocks()
            },
        )

    @Test
    fun `sync back-fills unread articles older than the last sync cursor`() = runTest(testDispatcher) {
        setupFreshRssAccount(lastSyncDate = 1_800_000_000)
        databaseHelper.insertFeedSource(listOf(hiddenFeedSource().toParsedFeedSource()))
        databaseHelper.updateLastSyncTimestamps(listOf(HIDDEN_FEED_ID), lastSyncTimestamp = 1)

        feedFetcherRepository.fetchFeeds()
        advanceUntilIdle()

        val items = getTimelineItems().filter { it.feed_source_id == HIDDEN_FEED_ID }
        assertEquals(setOf("000000000000000a", "000000000000000b"), items.map { it.url_hash }.toSet())
        assertTrue(items.all { it.is_read == false })
    }

    @Test
    fun `back-filled articles are not announced as new`() = runTest(testDispatcher) {
        setupFreshRssAccount(lastSyncDate = 1_800_000_000)
        databaseHelper.insertFeedSource(listOf(hiddenFeedSource().toParsedFeedSource()))
        databaseHelper.updateLastSyncTimestamps(listOf(HIDDEN_FEED_ID), lastSyncTimestamp = 1)
        databaseHelper.updateNotificationEnabledStatus(HIDDEN_FEED_ID, true)

        feedFetcherRepository.fetchFeeds()
        advanceUntilIdle()

        assertTrue(getTimelineItems().any { it.feed_source_id == HIDDEN_FEED_ID })
        assertTrue(feedFetcherRepository.getFeedSourceToNotify().isEmpty())
    }

    @Test
    fun `back-filled articles fetched by the server after the last sync stay pending`() = runTest(testDispatcher) {
        setupFreshRssAccount(lastSyncDate = 1_800_000_000)
        databaseHelper.insertFeedSource(
            listOf(hiddenFeedSource().toParsedFeedSource(), newsFeedSource().toParsedFeedSource()),
        )
        databaseHelper.updateLastSyncTimestamps(listOf(HIDDEN_FEED_ID, NEWS_FEED_ID), lastSyncTimestamp = 1)
        databaseHelper.updateNotificationEnabledStatus(HIDDEN_FEED_ID, true)
        databaseHelper.updateNotificationEnabledStatus(NEWS_FEED_ID, true)

        feedFetcherRepository.fetchFeeds()
        advanceUntilIdle()

        assertEquals(listOf(NEWS_FEED_ID), feedFetcherRepository.getFeedSourceToNotify().map { it.feedSourceId })
    }

    private fun setupFreshRssAccount(lastSyncDate: Long) {
        val settings: NetworkSettings = getKoin().get()
        settings.setSyncAccountType(SyncAccounts.FRESH_RSS)
        settings.setSyncUsername("testuser")
        settings.setSyncPwd("testpassword")
        settings.setSyncUrl("https://freshrss.example.com/api/greader.php/")
        settings.setLastSyncDate(lastSyncDate)
    }

    private suspend fun getTimelineItems() = databaseHelper.getFeedItems(
        feedFilter = FeedFilter.Timeline,
        pageSize = 50,
        showReadItems = true,
        sortOrder = FeedOrder.NEWEST_FIRST,
    )

    private fun hiddenFeedSource() = feedSource(id = HIDDEN_FEED_ID, host = "example.org")

    private fun newsFeedSource() = feedSource(id = NEWS_FEED_ID, host = "example.net")

    private fun feedSource(id: String, host: String) = FeedSource(
        id = id,
        url = "https://$host/feed",
        title = host,
        category = null,
        lastSyncTimestamp = null,
        logoUrl = null,
        websiteUrl = "https://$host/",
        fetchFailed = false,
        articleOpenMode = ArticleOpenMode.DEFAULT,
        isHiddenFromTimeline = false,
        isPinned = false,
        isNotificationEnabled = false,
        isHideImagesEnabled = false,
    )

    private companion object {
        const val HIDDEN_FEED_ID = "feed/243"
        const val NEWS_FEED_ID = "feed/244"
        val BACKFILL_CONTENTS = """
            {"items":[
              {"id":"tag:google.com,2005:reader/item/000000000000000a","published":1700000000,
               "title":"Old unread 1","canonical":[{"href":"https://example.org/old-1"}],
               "summary":{"content":"Old 1"},
               "origin":{"streamId":"feed/243","title":"Example Org","htmlUrl":"https://example.org/"},
               "categories":["user/-/state/com.google/reading-list"]},
              {"id":"tag:google.com,2005:reader/item/000000000000000b","published":1700000100,
               "title":"Old unread 2","canonical":[{"href":"https://example.org/old-2"}],
               "summary":{"content":"Old 2"},
               "origin":{"streamId":"feed/243","title":"Example Org","htmlUrl":"https://example.org/"},
               "categories":["user/-/state/com.google/reading-list"]},
              {"id":"tag:google.com,2005:reader/item/000000000000000c","published":1700000200,
               "crawlTimeMsec":"1900000000000",
               "title":"Arrived during the sync","canonical":[{"href":"https://example.net/new"}],
               "summary":{"content":"New"},
               "origin":{"streamId":"feed/244","title":"Example Net","htmlUrl":"https://example.net/"},
               "categories":["user/-/state/com.google/reading-list"]}
            ]}
        """.trimIndent()
    }
}

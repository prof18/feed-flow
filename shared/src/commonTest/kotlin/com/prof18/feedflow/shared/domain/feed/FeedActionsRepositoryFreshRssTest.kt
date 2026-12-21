package com.prof18.feedflow.shared.domain.feed

import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.model.FeedOrder
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.FeedSourceCategory
import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.feedsync.networkcore.NetworkSettings
import com.prof18.feedflow.feedsync.test.di.getFeedSyncTestModules
import com.prof18.feedflow.feedsync.test.greader.configureFreshRssMocks
import com.prof18.feedflow.shared.test.KoinTestBase
import com.prof18.feedflow.shared.test.TestDispatcherProvider.testDispatcher
import com.prof18.feedflow.shared.test.buildFeedItem
import com.prof18.feedflow.shared.test.insertFeedSourceWithCategory
import com.prof18.feedflow.shared.test.koin.TestModules
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.koin.core.module.Module
import org.koin.test.inject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class FeedActionsRepositoryFreshRssTest : KoinTestBase() {

    private val feedActionsRepository: FeedActionsRepository by inject()
    private val databaseHelper: DatabaseHelper by inject()
    private val feedStateRepository: FeedStateRepository by inject()

    override fun getTestModules(): List<Module> =
        TestModules.createTestModules() + getFeedSyncTestModules(
            gReaderProvider = SyncAccounts.FRESH_RSS,
            gReaderBaseURL = "https://freshrss.example.com/api/greader.php/",
            gReaderConfig = {
                configureFreshRssMocks()
            },
        )

    fun setupFreshRssAccount() {
        val settings: NetworkSettings = getKoin().get()
        settings.setSyncAccountType(SyncAccounts.FRESH_RSS)
        settings.setSyncUsername("testuser")
        settings.setSyncPwd("testpassword")
        settings.setSyncUrl("https://freshrss.example.com/api/greader.php/")
    }

    @Test
    fun `markAsRead should call gReaderRepository and update state`() = runTest(testDispatcher) {
        setupFreshRssAccount()
        val feedSource = createFeedSource("source-1", "Test Feed")
        databaseHelper.insertFeedSourceWithCategory(feedSource)

        val feedItems = listOf(
            buildFeedItem("0006494daa10a1e3", "Article 1", 10000L, feedSource),
            buildFeedItem("0006494daa10a1fc", "Article 2", 9000L, feedSource),
            buildFeedItem("0006494daa10a205", "Article 3", 8000L, feedSource),
        )
        databaseHelper.insertFeedItems(feedItems, lastSyncTimestamp = 0)
        feedStateRepository.getFeeds()
        advanceUntilIdle()

        val itemIds = feedItems.map { FeedItemId(it.id) }.toHashSet()

        feedActionsRepository.markAsRead(itemIds)
        advanceUntilIdle()

        val updatedItems = databaseHelper.getFeedItems(
            feedFilter = FeedFilter.Timeline,
            pageSize = 10,
            showReadItems = true,
            sortOrder = FeedOrder.NEWEST_FIRST,
        )
        itemIds.forEach { itemId ->
            val item = updatedItems.find { it.url_hash == itemId.id }
            assertNotNull(item, "Item ${itemId.id} should exist")
            assertTrue(item.is_read, "Item ${itemId.id} should be marked as read")
        }
    }

    @Test
    fun `markAllAboveAsRead should mark items above target as read`() = runTest(testDispatcher) {
        setupFreshRssAccount()
        val feedSource = createFeedSource("source-1", "Test Feed")
        databaseHelper.insertFeedSourceWithCategory(feedSource)

        val feedItems = listOf(
            buildFeedItem("0006494daa10a1e3", "Article 1", 10000L, feedSource),
            buildFeedItem("0006494daa10a1fc", "Article 2", 9000L, feedSource),
            buildFeedItem("0006494daa10a205", "Article 3", 8000L, feedSource),
            buildFeedItem("0006494daa10a20e", "Article 4", 7000L, feedSource),
            buildFeedItem("0006494daa10a217", "Article 5", 6000L, feedSource),
        )
        databaseHelper.insertFeedItems(feedItems, lastSyncTimestamp = 0)
        feedStateRepository.getFeeds()
        advanceUntilIdle()

        val targetItem = feedItems[2]
        feedStateRepository.updateFeedFilter(FeedFilter.Timeline)
        advanceUntilIdle()

        feedActionsRepository.markAllAboveAsRead(targetItem.id)
        advanceUntilIdle()

        val updatedItems = databaseHelper.getFeedItems(
            feedFilter = FeedFilter.Timeline,
            pageSize = 10,
            showReadItems = true,
            sortOrder = FeedOrder.NEWEST_FIRST,
        )
        val targetIndex = feedItems.indexOfFirst { it.id == targetItem.id }
        feedItems.forEachIndexed { index, feedItem ->
            val item = updatedItems.find { it.url_hash == feedItem.id }
            assertNotNull(item, "Item ${feedItem.id} should exist")
            if (index < targetIndex) {
                assertTrue(item.is_read, "Item above target should be marked as read: ${feedItem.id}")
            } else {
                assertFalse(item.is_read, "Target or item below it should not be marked as read: ${feedItem.id}")
            }
        }
    }

    @Test
    fun `markAllBelowAsRead should mark items below target as read`() = runTest(testDispatcher) {
        setupFreshRssAccount()
        val feedSource = createFeedSource("source-1", "Test Feed")
        databaseHelper.insertFeedSourceWithCategory(feedSource)

        val feedItems = listOf(
            buildFeedItem("0006494daa10a1e3", "Article 1", 10000L, feedSource),
            buildFeedItem("0006494daa10a1fc", "Article 2", 9000L, feedSource),
            buildFeedItem("0006494daa10a205", "Article 3", 8000L, feedSource),
            buildFeedItem("0006494daa10a20e", "Article 4", 7000L, feedSource),
            buildFeedItem("0006494daa10a217", "Article 5", 6000L, feedSource),
        )
        databaseHelper.insertFeedItems(feedItems, lastSyncTimestamp = 0)
        feedStateRepository.getFeeds()
        advanceUntilIdle()

        val targetItem = feedItems[2]
        feedStateRepository.updateFeedFilter(FeedFilter.Timeline)
        advanceUntilIdle()

        feedActionsRepository.markAllBelowAsRead(targetItem.id)
        advanceUntilIdle()

        val updatedItems = databaseHelper.getFeedItems(
            feedFilter = FeedFilter.Timeline,
            pageSize = 10,
            showReadItems = true,
            sortOrder = FeedOrder.NEWEST_FIRST,
        )
        val targetIndex = feedItems.indexOfFirst { it.id == targetItem.id }
        feedItems.forEachIndexed { index, feedItem ->
            val item = updatedItems.find { it.url_hash == feedItem.id }
            assertNotNull(item, "Item ${feedItem.id} should exist")
            if (index > targetIndex) {
                assertTrue(item.is_read, "Item below target should be marked as read: ${feedItem.id}")
            } else {
                assertFalse(item.is_read, "Target or item above it should not be marked as read: ${feedItem.id}")
            }
        }
    }

    @Test
    fun `markAllFeedAsRead should mark all items in the feed as read`() = runTest(testDispatcher) {
        setupFreshRssAccount()
        val feedSource = createFeedSource("source-1", "Test Feed")
        databaseHelper.insertFeedSourceWithCategory(feedSource)

        val feedItems = listOf(
            buildFeedItem("0006494daa10a1e3", "Article 1", 10000L, feedSource),
            buildFeedItem("0006494daa10a1fc", "Article 2", 9000L, feedSource),
            buildFeedItem("0006494daa10a205", "Article 3", 8000L, feedSource),
            buildFeedItem("0006494daa10a20e", "Article 4", 7000L, feedSource),
            buildFeedItem("0006494daa10a217", "Article 5", 6000L, feedSource),
        )
        databaseHelper.insertFeedItems(feedItems, lastSyncTimestamp = 0)
        feedStateRepository.getFeeds()
        advanceUntilIdle()

        feedStateRepository.updateFeedSourceFilter(feedSource.id)
        advanceUntilIdle()

        feedActionsRepository.markAllFeedAsRead(FeedFilter.Source(feedSource))
        advanceUntilIdle()

        val dbFeedSource = databaseHelper.getFeedSource(feedSource.id)
        assertNotNull(dbFeedSource, "Feed source should exist")
        val updatedItems = databaseHelper.getFeedItems(
            feedFilter = FeedFilter.Source(dbFeedSource),
            pageSize = 10,
            showReadItems = true,
            sortOrder = FeedOrder.NEWEST_FIRST,
        )
        feedItems.forEach { feedItem ->
            val item = updatedItems.find { it.url_hash == feedItem.id }
            assertNotNull(item, "Item ${feedItem.id} should exist")
            assertTrue(item.is_read, "All items should be marked as read: ${feedItem.id}")
        }
    }

    @Test
    fun `marking Uncategorized as read leaves categorized articles unread`() = runTest(testDispatcher) {
        setupFreshRssAccount()
        val tech = FeedSourceCategory(id = "tech", title = "Tech")
        val uncategorizedSource = createFeedSource("source-1", "Loose Feed")
        val techSource = createFeedSource("source-2", "Tech Feed", tech)
        databaseHelper.insertCategories(listOf(tech))
        databaseHelper.insertFeedSourceWithCategory(uncategorizedSource)
        databaseHelper.insertFeedSourceWithCategory(techSource)
        databaseHelper.insertFeedItems(
            listOf(
                buildFeedItem("0006494daa10a1e3", "Loose article", 10000L, uncategorizedSource),
                buildFeedItem("0006494daa10a1fc", "Tech article", 9000L, techSource),
            ),
            lastSyncTimestamp = 0,
        )

        feedActionsRepository.markAllFeedAsRead(FeedFilter.Uncategorized)
        advanceUntilIdle()

        val readStatus = databaseHelper.getFeedItems(
            feedFilter = FeedFilter.Timeline,
            pageSize = 10,
            showReadItems = true,
            sortOrder = FeedOrder.NEWEST_FIRST,
        ).associate { it.url_hash to it.is_read }
        assertEquals(mapOf("0006494daa10a1e3" to true, "0006494daa10a1fc" to false), readStatus)
    }

    @Test
    fun `updateBookmarkStatus should star item when isBookmarked is true`() = runTest(testDispatcher) {
        setupFreshRssAccount()
        val feedSource = createFeedSource("source-1", "Test Feed")
        databaseHelper.insertFeedSourceWithCategory(feedSource)

        val feedItem = buildFeedItem(
            id = "0006494daa10a1fc",
            title = "Test Article",
            pubDateMillis = 10000L,
            source = feedSource,
        )
        databaseHelper.insertFeedItems(listOf(feedItem), lastSyncTimestamp = 0)
        feedStateRepository.getFeeds()
        advanceUntilIdle()

        val feedItemId = FeedItemId(feedItem.id)

        feedActionsRepository.updateBookmarkStatus(feedItemId, isBookmarked = true)
        advanceUntilIdle()

        val updatedItems = databaseHelper.getFeedItems(
            feedFilter = FeedFilter.Timeline,
            pageSize = 10,
            showReadItems = true,
            sortOrder = FeedOrder.NEWEST_FIRST,
        )
        val updatedItem = updatedItems.find { it.url_hash == feedItem.id }
        assertNotNull(updatedItem, "Item should exist")
        assertTrue(updatedItem.is_bookmarked, "Item should be bookmarked")
    }

    @Test
    fun `updateBookmarkStatus should unstar item when isBookmarked is false`() = runTest(testDispatcher) {
        setupFreshRssAccount()
        val feedSource = createFeedSource("source-1", "Test Feed")
        databaseHelper.insertFeedSourceWithCategory(feedSource)

        val feedItem = buildFeedItem(
            id = "0006494daa10a1fc",
            title = "Test Article",
            pubDateMillis = 10000L,
            source = feedSource,
        )
        databaseHelper.insertFeedItems(listOf(feedItem), lastSyncTimestamp = 0)
        databaseHelper.updateBookmarkStatus(feedItemId = FeedItemId(feedItem.id), isBookmarked = true)
        feedStateRepository.getFeeds()
        advanceUntilIdle()

        val feedItemId = FeedItemId(feedItem.id)

        feedActionsRepository.updateBookmarkStatus(feedItemId, isBookmarked = false)
        advanceUntilIdle()

        val updatedItems = databaseHelper.getFeedItems(
            feedFilter = FeedFilter.Timeline,
            pageSize = 10,
            showReadItems = true,
            sortOrder = FeedOrder.NEWEST_FIRST,
        )
        val updatedItem = updatedItems.find { it.url_hash == feedItem.id }
        assertNotNull(updatedItem, "Item should exist")
        assertFalse(updatedItem.is_bookmarked, "Item should not be bookmarked")
    }

    @Test
    fun `updateReadStatus should mark item as read when isRead is true`() = runTest(testDispatcher) {
        setupFreshRssAccount()
        val feedSource = createFeedSource("source-1", "Test Feed")
        databaseHelper.insertFeedSourceWithCategory(feedSource)

        val feedItem = buildFeedItem(
            id = "0006494daa10a1e3",
            title = "Test Article",
            pubDateMillis = 10000L,
            source = feedSource,
        )
        databaseHelper.insertFeedItems(listOf(feedItem), lastSyncTimestamp = 0)
        feedStateRepository.getFeeds()
        advanceUntilIdle()

        val feedItemId = FeedItemId(feedItem.id)

        feedActionsRepository.updateReadStatus(feedItemId, isRead = true)
        advanceUntilIdle()

        val updatedItems = databaseHelper.getFeedItems(
            feedFilter = FeedFilter.Timeline,
            pageSize = 10,
            showReadItems = true,
            sortOrder = FeedOrder.NEWEST_FIRST,
        )
        val updatedItem = updatedItems.find { it.url_hash == feedItem.id }
        assertNotNull(updatedItem, "Item should exist")
        assertTrue(updatedItem.is_read, "Item should be marked as read")
    }

    @Test
    fun `updateReadStatus should mark item as unread when isRead is false`() = runTest(testDispatcher) {
        setupFreshRssAccount()
        val feedSource = createFeedSource("source-1", "Test Feed")
        databaseHelper.insertFeedSourceWithCategory(feedSource)

        val feedItem = buildFeedItem(
            id = "0006494daa10a1e3",
            title = "Test Article",
            pubDateMillis = 10000L,
            source = feedSource,
        )
        databaseHelper.insertFeedItems(listOf(feedItem), lastSyncTimestamp = 0)
        databaseHelper.updateReadStatus(feedItemId = FeedItemId(feedItem.id), isRead = true)
        feedStateRepository.getFeeds()
        advanceUntilIdle()

        val feedItemId = FeedItemId(feedItem.id)

        feedActionsRepository.updateReadStatus(feedItemId, isRead = false)
        advanceUntilIdle()

        val updatedItems = databaseHelper.getFeedItems(
            feedFilter = FeedFilter.Timeline,
            pageSize = 10,
            showReadItems = true,
            sortOrder = FeedOrder.NEWEST_FIRST,
        )
        val updatedItem = updatedItems.find { it.url_hash == feedItem.id }
        assertNotNull(updatedItem, "Item should exist")
        assertFalse(updatedItem.is_read, "Item should be marked as unread")
    }

    private fun createFeedSource(
        id: String,
        title: String,
        category: FeedSourceCategory? = null,
    ): FeedSource = FeedSource(
        id = id,
        url = "https://example.com/$id/feed.xml",
        title = title,
        category = category,
        lastSyncTimestamp = null,
        logoUrl = null,
        websiteUrl = "https://example.com/$id",
        fetchFailed = false,
        articleOpenMode = com.prof18.feedflow.core.model.ArticleOpenMode.DEFAULT,
        isHiddenFromTimeline = false,
        isPinned = false,
        isNotificationEnabled = false,
        isHideImagesEnabled = false,
    )
}

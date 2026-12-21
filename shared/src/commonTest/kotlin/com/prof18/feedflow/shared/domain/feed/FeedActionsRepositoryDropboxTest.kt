package com.prof18.feedflow.shared.domain.feed

import com.prof18.feedflow.core.model.ArticleOpenMode
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.model.FeedOrder
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.FeedSourceCategory
import com.prof18.feedflow.core.model.SyncedFeedItem
import com.prof18.feedflow.database.CloudArticleFlag
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.feedsync.database.data.SyncedDatabaseHelper
import com.prof18.feedflow.feedsync.dropbox.DropboxSettings
import com.prof18.feedflow.shared.data.SettingsRepository
import com.prof18.feedflow.shared.domain.feedsync.PendingCloudChangesManager
import com.prof18.feedflow.shared.test.KoinTestBase
import com.prof18.feedflow.shared.test.TestDispatcherProvider.testDispatcher
import com.prof18.feedflow.shared.test.buildFeedItem
import com.prof18.feedflow.shared.test.insertFeedSourceWithCategory
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.koin.test.inject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FeedActionsRepositoryDropboxTest : KoinTestBase() {

    private val feedActionsRepository: FeedActionsRepository by inject()
    private val databaseHelper: DatabaseHelper by inject()
    private val syncedDatabaseHelper: SyncedDatabaseHelper by inject()
    private val dropboxSettings: DropboxSettings by inject()
    private val settingsRepository: SettingsRepository by inject()
    private val pendingCloudChanges: PendingCloudChangesManager by inject()

    @Test
    fun `marking item as unread updates Dropbox sync state`() = runTest(testDispatcher) {
        enableDropboxSync()
        val feedItemId = insertFeedItem()
        databaseHelper.updateReadStatus(feedItemId, isRead = true)
        syncedDatabaseHelper.insertFeedItems(
            listOf(SyncedFeedItem(id = feedItemId.id, isRead = true, isBookmarked = true)),
        )

        feedActionsRepository.updateReadStatus(feedItemId, isRead = false)

        assertPendingFalseField(CloudArticleFlag.READ)
        pendingCloudChanges.applyChangesToSyncDatabase(pendingCloudChanges.capturePendingChanges())
        val syncedItem = syncedDatabaseHelper.getAllFeedItems().single()
        assertFalse(syncedItem.isRead)
        assertTrue(syncedItem.isBookmarked)
        assertTrue(settingsRepository.getIsSyncUploadRequired())
    }

    @Test
    fun `removing bookmark updates Dropbox sync state`() = runTest(testDispatcher) {
        enableDropboxSync()
        val feedItemId = insertFeedItem()
        syncedDatabaseHelper.insertFeedItems(
            listOf(SyncedFeedItem(id = feedItemId.id, isRead = true, isBookmarked = true)),
        )

        feedActionsRepository.updateBookmarkStatus(feedItemId, isBookmarked = false)

        assertPendingFalseField(CloudArticleFlag.BOOKMARK)
        pendingCloudChanges.applyChangesToSyncDatabase(pendingCloudChanges.capturePendingChanges())
        val syncedItem = syncedDatabaseHelper.getAllFeedItems().single()
        assertTrue(syncedItem.isRead)
        assertFalse(syncedItem.isBookmarked)
        assertTrue(settingsRepository.getIsSyncUploadRequired())
    }

    @Test
    fun `marking Uncategorized as read leaves categorized articles unread`() = runTest(testDispatcher) {
        enableDropboxSync()
        val tech = FeedSourceCategory(id = "tech", title = "Tech")
        val uncategorizedSource = createFeedSource()
        val techSource = createFeedSource(id = "source-2", category = tech)
        databaseHelper.insertCategories(listOf(tech))
        databaseHelper.insertFeedSourceWithCategory(uncategorizedSource)
        databaseHelper.insertFeedSourceWithCategory(techSource)
        databaseHelper.insertFeedItems(
            listOf(
                buildFeedItem("item-1", "Loose article", 10000L, uncategorizedSource),
                buildFeedItem("item-2", "Tech article", 9000L, techSource),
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
        assertEquals(mapOf("item-1" to true, "item-2" to false), readStatus)

        val session = requireNotNull(pendingCloudChanges.sessionForEdit())
        val pending = databaseHelper.getCloudPendingArticleFlags(session).single()
        assertEquals(CloudArticleFlag.READ, pending.field)
        assertTrue(pending.value)
    }

    private suspend fun assertPendingFalseField(field: CloudArticleFlag) {
        val session = requireNotNull(pendingCloudChanges.sessionForEdit())
        val pending = databaseHelper.getCloudPendingArticleFlags(session).single()
        assertEquals(field, pending.field)
        assertFalse(pending.value)
    }

    private fun enableDropboxSync() {
        dropboxSettings.setDropboxData("test-credentials")
    }

    private suspend fun insertFeedItem(): FeedItemId {
        val feedSource = createFeedSource()
        databaseHelper.insertFeedSourceWithCategory(feedSource)
        val feedItem = buildFeedItem("item-1", "Article 1", 10000L, feedSource)
        databaseHelper.insertFeedItems(listOf(feedItem), lastSyncTimestamp = 0)
        return FeedItemId(feedItem.id)
    }

    private fun createFeedSource(
        id: String = "source-1",
        category: FeedSourceCategory? = null,
    ): FeedSource = FeedSource(
        id = id,
        url = "https://example.com/$id/feed.xml",
        title = "Test Feed",
        category = category,
        lastSyncTimestamp = null,
        logoUrl = null,
        websiteUrl = "https://example.com/$id",
        fetchFailed = false,
        articleOpenMode = ArticleOpenMode.DEFAULT,
        isHiddenFromTimeline = false,
        isPinned = false,
        isNotificationEnabled = false,
        isHideImagesEnabled = false,
    )
}

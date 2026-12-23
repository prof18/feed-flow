package com.prof18.feedflow.shared.domain.feed

import app.cash.turbine.test
import com.prof18.feedflow.core.domain.DateFormatter
import com.prof18.feedflow.core.model.ArticleOpenMode
import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.FeedSourceCategory
import com.prof18.feedflow.core.model.WidgetContentFilter
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.shared.data.FeedAppearanceSettingsRepository
import com.prof18.feedflow.shared.test.KoinTestBase
import com.prof18.feedflow.shared.test.TestDispatcherProvider.testDispatcher
import com.prof18.feedflow.shared.test.buildFeedItem
import com.prof18.feedflow.shared.test.toParsedFeedSource
import kotlinx.coroutines.test.runTest
import org.koin.test.inject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class FeedWidgetRepositoryTest : KoinTestBase() {

    private val databaseHelper: DatabaseHelper by inject()
    private val dateFormatter: DateFormatter by inject()
    private val feedAppearanceSettingsRepository: FeedAppearanceSettingsRepository by inject()

    private fun createRepository(): FeedWidgetRepository =
        FeedWidgetRepository(
            databaseHelper = databaseHelper,
            dateFormatter = dateFormatter,
            feedAppearanceSettingsRepository = feedAppearanceSettingsRepository,
        )

    @Test
    fun `getFeeds returns unread items ordered by newest first`() = runTest(testDispatcher) {
        val feedSource = createFeedSource(id = "source-1", title = "Widget Feed")
        databaseHelper.insertFeedSource(listOf(feedSource.toParsedFeedSource()))

        val items = listOf(
            buildFeedItem(
                id = "item-1",
                title = "Older",
                pubDateMillis = 1000,
                source = feedSource,
            ),
            buildFeedItem(
                id = "item-2",
                title = "Newer",
                pubDateMillis = 2000,
                source = feedSource,
            ),
        )
        databaseHelper.insertFeedItems(items, lastSyncTimestamp = 0)
        databaseHelper.updateReadStatus(FeedItemId("item-1"), isRead = true)

        val repository = createRepository()

        repository.getFeeds().test {
            val result = awaitItem()
            assertEquals(1, result.size)
            assertEquals("item-2", result.first().id)
            assertNotNull(result.first().dateString)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `getFeeds shows the post text for items without a title`() = runTest(testDispatcher) {
        val feedSource = createFeedSource(id = "source-1", title = "Mastodon Feed")
        databaseHelper.insertFeedSource(listOf(feedSource.toParsedFeedSource()))
        databaseHelper.insertFeedItems(
            listOf(
                buildFeedItem(id = "titled", title = "Title", pubDateMillis = 3, source = feedSource),
                buildFeedItem(id = "no-title", title = null, pubDateMillis = 2, source = feedSource),
                buildFeedItem(id = "blank-title", title = " ", pubDateMillis = 1, source = feedSource),
            ).map { it.copy(subtitle = "Post text of ${it.id}") },
            lastSyncTimestamp = 0,
        )

        createRepository().getFeeds().test {
            assertEquals(
                listOf("Title", "Post text of no-title", "Post text of blank-title"),
                awaitItem().map { it.title },
            )
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `getFeeds hides date when setting is enabled`() = runTest(testDispatcher) {
        feedAppearanceSettingsRepository.setHideDate(true)

        val feedSource = createFeedSource(id = "source-1", title = "Widget Feed")
        databaseHelper.insertFeedSource(listOf(feedSource.toParsedFeedSource()))
        databaseHelper.insertFeedItems(
            listOf(
                buildFeedItem(
                    id = "item-1",
                    title = "Item",
                    pubDateMillis = 1000,
                    source = feedSource,
                ),
            ),
            lastSyncTimestamp = 0,
        )

        val repository = createRepository()

        repository.getFeeds().test {
            val result = awaitItem()
            assertEquals(1, result.size)
            assertNull(result.first().dateString)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `getFeedItemById returns url info when available`() = runTest(testDispatcher) {
        val feedSource = createFeedSource(id = "source-1", title = "Widget Feed")
        databaseHelper.insertFeedSource(listOf(feedSource.toParsedFeedSource()))
        databaseHelper.insertFeedItems(
            listOf(
                buildFeedItem(
                    id = "item-1",
                    title = "Item",
                    pubDateMillis = 1000,
                    source = feedSource,
                ),
            ),
            lastSyncTimestamp = 0,
        )

        val repository = createRepository()
        val info = repository.getFeedItemById(FeedItemId("item-1"))

        assertNotNull(info)
        assertEquals("item-1", info.id)
        assertEquals("https://example.com/item-1", info.url)
        assertEquals("Item", info.title)
        assertEquals(ArticleOpenMode.DEFAULT, info.articleOpenMode)
    }

    @Test
    fun `source filter returns only unread items from source`() = runTest(testDispatcher) {
        val source = createFeedSource(id = "source-1", title = "One")
        val other = createFeedSource(id = "source-2", title = "Two")
        databaseHelper.insertFeedSource(listOf(source.toParsedFeedSource(), other.toParsedFeedSource()))
        databaseHelper.insertFeedItems(
            listOf(
                buildFeedItem(id = "one", title = "One", pubDateMillis = 2, source = source),
                buildFeedItem(id = "read", title = "Read", pubDateMillis = 3, source = source),
                buildFeedItem(id = "two", title = "Two", pubDateMillis = 1, source = other),
            ),
            lastSyncTimestamp = 0,
        )
        databaseHelper.updateReadStatus(FeedItemId("read"), isRead = true)

        createRepository().getFeeds(WidgetContentFilter.Source(source.id)).test {
            assertEquals(listOf("one"), awaitItem().map { it.id })
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `category filter returns only category items`() = runTest(testDispatcher) {
        val category = FeedSourceCategory(id = "cat", title = "Category")
        val source = createFeedSource(id = "source-1", title = "One").copy(category = category)
        val other = createFeedSource(id = "source-2", title = "Two")
        databaseHelper.insertCategories(listOf(category))
        databaseHelper.insertFeedSource(listOf(source.toParsedFeedSource(), other.toParsedFeedSource()))
        databaseHelper.insertFeedItems(
            listOf(
                buildFeedItem(id = "one", title = "One", pubDateMillis = 2, source = source),
                buildFeedItem(id = "two", title = "Two", pubDateMillis = 1, source = other),
            ),
            lastSyncTimestamp = 0,
        )

        createRepository().getFeeds(WidgetContentFilter.Category(category.id)).test {
            assertEquals(listOf("one"), awaitItem().map { it.id })
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `bookmarks filter includes read items`() = runTest(testDispatcher) {
        val source = createFeedSource(id = "source-1", title = "One")
        databaseHelper.insertFeedSource(listOf(source.toParsedFeedSource()))
        databaseHelper.insertFeedItems(
            listOf(buildFeedItem(id = "one", title = "One", pubDateMillis = 1, source = source)),
            lastSyncTimestamp = 0,
        )
        databaseHelper.updateReadStatus(FeedItemId("one"), true)
        databaseHelper.updateBookmarkStatus(FeedItemId("one"), true)

        createRepository().getFeeds(WidgetContentFilter.Bookmarks).test {
            assertEquals(listOf("one"), awaitItem().map { it.id })
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `resolve and title handle missing and existing targets`() = runTest(testDispatcher) {
        val source = createFeedSource(id = "source-1", title = "One")
        databaseHelper.insertFeedSource(listOf(source.toParsedFeedSource()))

        val repository = createRepository()

        assertEquals(
            WidgetContentFilter.Timeline,
            repository.resolveFilter(WidgetContentFilter.Category("missing")),
        )
        assertEquals(
            WidgetContentFilter.Source(source.id),
            repository.resolveFilter(WidgetContentFilter.Source(source.id)),
        )
        assertEquals("One", repository.getWidgetTitle(WidgetContentFilter.Source(source.id)))
        assertNull(repository.getWidgetTitle(WidgetContentFilter.Timeline))
    }

    @Test
    fun `render state follows category rename and falls back after deletion`() = runTest(testDispatcher) {
        val category = FeedSourceCategory(id = "cat", title = "Original")
        val source = createFeedSource(id = "source-1", title = "One").copy(category = category)
        databaseHelper.insertCategories(listOf(category))
        databaseHelper.insertFeedSource(listOf(source.toParsedFeedSource()))
        databaseHelper.insertFeedItems(
            listOf(buildFeedItem(id = "one", title = "One", pubDateMillis = 1, source = source)),
            lastSyncTimestamp = 0,
        )

        createRepository().getWidgetRenderState(WidgetContentFilter.Category(category.id)).test {
            val initialState = awaitItem()
            assertEquals(WidgetContentFilter.Category(category.id), initialState.contentFilter)
            assertEquals("Original", initialState.title)
            assertEquals(listOf("one"), initialState.feedItems.map { it.id })

            databaseHelper.updateCategoryName(category.id, "Renamed")
            assertEquals("Renamed", awaitItem().title)

            databaseHelper.deleteCategory(category.id)
            var fallbackState = awaitItem()
            while (fallbackState.contentFilter != WidgetContentFilter.Timeline) {
                fallbackState = awaitItem()
            }
            assertNull(fallbackState.title)
            assertEquals(listOf("one"), fallbackState.feedItems.map { it.id })
            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun createFeedSource(
        id: String,
        title: String,
    ): FeedSource = FeedSource(
        id = id,
        url = "https://example.com/$id/rss.xml",
        title = title,
        category = null,
        lastSyncTimestamp = null,
        logoUrl = null,
        websiteUrl = "https://example.com",
        fetchFailed = false,
        articleOpenMode = ArticleOpenMode.DEFAULT,
        isHiddenFromTimeline = false,
        isPinned = false,
        isNotificationEnabled = false,
        isHideImagesEnabled = false,
    )
}

package com.prof18.feedflow.shared.presentation

import app.cash.turbine.Event
import app.cash.turbine.test
import com.prof18.feedflow.core.domain.FeedSourceLogoRetriever
import com.prof18.feedflow.core.domain.HtmlParser
import com.prof18.feedflow.core.domain.ParsedFeedContent
import com.prof18.feedflow.core.model.ArticleOpenMode
import com.prof18.feedflow.core.model.CategoryId
import com.prof18.feedflow.core.model.CategoryName
import com.prof18.feedflow.core.model.DrawerItem
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.model.FeedOperation
import com.prof18.feedflow.core.model.FeedOrder
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.FeedSourceCategory
import com.prof18.feedflow.core.model.FeedUpdateStatus
import com.prof18.feedflow.core.model.FinishedFeedUpdateStatus
import com.prof18.feedflow.core.model.StartedFeedUpdateStatus
import com.prof18.feedflow.core.model.ThemeMode
import com.prof18.feedflow.core.model.VisibleFeedItem
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.shared.data.SettingsRepository
import com.prof18.feedflow.shared.domain.feed.FeedStateRepository
import com.prof18.feedflow.shared.domain.feed.RssParserWrapper
import com.prof18.feedflow.shared.domain.network.NetworkConnectivity
import com.prof18.feedflow.shared.presentation.model.DatabaseError
import com.prof18.feedflow.shared.presentation.model.DeleteFeedSourceError
import com.prof18.feedflow.shared.presentation.model.SyncError
import com.prof18.feedflow.shared.presentation.model.UIErrorState
import com.prof18.feedflow.shared.test.FakeNetworkConnectivity
import com.prof18.feedflow.shared.test.KoinTestBase
import com.prof18.feedflow.shared.test.TestDispatcherProvider.testDispatcher
import com.prof18.feedflow.shared.test.buildFeedItem
import com.prof18.feedflow.shared.test.generators.FeedSourceGenerator
import com.prof18.feedflow.shared.test.generators.RssChannelGenerator
import com.prof18.feedflow.shared.test.generators.RssItemGenerator
import com.prof18.feedflow.shared.test.toParsedFeedSource
import com.prof18.rssparser.model.RssChannel
import com.prof18.rssparser.model.RssItem
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.koin.core.module.Module
import org.koin.dsl.module
import org.koin.test.get
import org.koin.test.inject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds
import com.prof18.feedflow.core.model.DatabaseError as DatabaseErrorCode

class HomeViewModelTest : KoinTestBase() {

    private val databaseHelper: DatabaseHelper by inject()
    private val settingsRepository: SettingsRepository by inject()
    private val feedStateRepository: FeedStateRepository by inject()

    private val fakeRssParser = FakeRssParserWrapper()
    private val fakeLogoRetriever = FakeFeedSourceLogoRetriever()

    override fun getTestModules(): List<Module> = super.getTestModules() + module {
        single<RssParserWrapper> { fakeRssParser }
        factory<FeedSourceLogoRetriever> { fakeLogoRetriever }
        single<HtmlParser> { FakeHtmlParser() }
    }

    @Test
    fun `drawer state uses uncategorized sources when only null category exists`() = runTest(testDispatcher) {
        val feedSourceA = createFeedSource(id = "source-a", title = "Alpha", isPinned = true)
        val feedSourceB = createFeedSource(id = "source-b", title = "Beta", isPinned = false)
        insertFeedSources(feedSourceA, feedSourceB)
        databaseHelper.insertFeedSourcePreference(
            feedSourceId = feedSourceA.id,
            articleOpenMode = ArticleOpenMode.DEFAULT,
            isHidden = false,
            isPinned = true,
            isNotificationEnabled = false,
            isHideImagesEnabled = false,
        )

        val items = listOf(
            buildFeedItem(
                id = "item-1",
                title = "Unread",
                pubDateMillis = 2000,
                source = feedSourceA,
            ),
            buildFeedItem(
                id = "item-2",
                title = "Read",
                pubDateMillis = 1000,
                source = feedSourceB,
            ),
            buildFeedItem(
                id = "item-3",
                title = "Bookmarked",
                pubDateMillis = 1500,
                source = feedSourceB,
            ),
        )
        databaseHelper.insertFeedItems(items, lastSyncTimestamp = 0)
        databaseHelper.updateReadStatus(FeedItemId("item-2"), isRead = true)
        databaseHelper.updateBookmarkStatus(FeedItemId("item-3"), isBookmarked = true)

        val viewModel = getViewModel()
        advanceUntilIdle()

        val state = viewModel.navDrawerState.value
        assertEquals(2L, (state.timeline.first() as DrawerItem.Timeline).unreadCount)
        assertEquals(DrawerItem.Bookmarks, state.bookmarks.single())
        assertEquals(1, state.pinnedFeedSources.size)
        assertEquals(2, state.feedSourcesWithoutCategory.size)
        assertTrue(state.feedSourcesByCategory.isEmpty())
    }

    @Test
    fun `drawer groups sources by category and counts hidden feeds only in their category`() = runTest(testDispatcher) {
        val category = FeedSourceCategory(id = "category-1", title = "Tech")
        val emptyCategory = FeedSourceCategory(id = "category-2", title = "Empty")

        val visibleSource = createFeedSource(
            id = "source-1",
            title = "Visible feed",
            category = category,
        )
        val hiddenSource = createFeedSource(
            id = "source-2",
            title = "Hidden feed",
            category = category,
        )
        insertFeedSources(visibleSource, hiddenSource)
        databaseHelper.insertCategories(listOf(emptyCategory))
        databaseHelper.insertFeedSourcePreference(
            feedSourceId = hiddenSource.id,
            articleOpenMode = ArticleOpenMode.DEFAULT,
            isHidden = true,
            isPinned = false,
            isNotificationEnabled = false,
            isHideImagesEnabled = false,
        )
        databaseHelper.insertFeedItems(
            listOf(
                buildFeedItem(id = "item-1", title = "Visible unread", pubDateMillis = 1000, source = visibleSource),
                buildFeedItem(id = "item-2", title = "Hidden unread", pubDateMillis = 2000, source = hiddenSource),
            ),
            lastSyncTimestamp = 0,
        )

        val viewModel = getViewModel()
        advanceUntilIdle()

        val state = viewModel.navDrawerState.value
        assertTrue(state.feedSourcesWithoutCategory.isEmpty())
        assertEquals(1, state.feedSourcesByCategory.size)
        assertEquals(2, state.categories.size)
        assertEquals(
            1L,
            (state.timeline.single() as DrawerItem.Timeline).unreadCount,
            "Timeline unread count excludes feeds hidden from Timeline",
        )
        val unreadCountsByCategory = state.categories.filterIsInstance<DrawerItem.DrawerCategory>()
            .associate { it.category.id to it.unreadCount }
        assertEquals(
            2L,
            unreadCountsByCategory[category.id],
            "Category unread count includes feeds hidden from Timeline",
        )
        assertEquals(0L, unreadCountsByCategory[emptyCategory.id], "Empty category has zero unread articles")
    }

    @Test
    fun `drawer categories start closed and the open ones survive a restart`() = runTest(testDispatcher) {
        val viewModel = getViewModel()
        assertEquals(emptySet(), viewModel.expandedDrawerCategoryIds.value)

        viewModel.toggleDrawerCategory("uncategorized")
        viewModel.toggleDrawerCategory("category-1")
        assertEquals(setOf("uncategorized", "category-1"), viewModel.expandedDrawerCategoryIds.value)

        viewModel.toggleDrawerCategory("category-1")
        val settingsAfterRestart = SettingsRepository(settings = get())
        assertEquals(setOf("uncategorized"), settingsAfterRestart.expandedDrawerCategoryIdsFlow.value)
    }

    @Test
    fun `offline error from a refresh before Home collects is delivered once collected`() = runTest(testDispatcher) {
        insertFeedSources(createFeedSource(id = "source-1", title = "Source 1"))
        (get<NetworkConnectivity>() as FakeNetworkConnectivity).online = false
        val viewModel = getViewModel()

        viewModel.refreshCurrentFilter()
        advanceUntilIdle()

        viewModel.errorState.test {
            assertEquals(UIErrorState.Offline, awaitItem())
        }
    }

    @Test
    fun `onAppLaunch fetches once`() = runTest(testDispatcher) {
        val feedSource = createFeedSource(id = "source-1", title = "Source 1")
        insertFeedSources(feedSource)

        val channel = createChannel(
            title = "Feed",
            link = "https://example.com",
            items = listOf(createItem(id = "item-1", title = "Item 1", link = "https://example.com/1")),
        )
        fakeRssParser.setChannel(feedSource.url, channel)

        val viewModel = getViewModel()

        viewModel.onAppLaunch()
        advanceUntilIdle()

        assertEquals(1, viewModel.feedState.value.size)
        assertEquals(1, fakeRssParser.callCount)

        viewModel.onAppLaunch()
        advanceUntilIdle()

        assertEquals(1, fakeRssParser.callCount)
    }

    @Test
    fun `loading state stays loading on launch until the fetch finishes`() = runTest(testDispatcher) {
        settingsRepository.setRefreshFeedsOnLaunch(true)
        val feedSource = createFeedSource(id = "source-1", title = "Source 1")
        insertFeedSources(feedSource)
        fakeRssParser.setChannel(feedSource.url, createChannel(title = "Feed", link = "https://example.com"))

        val viewModel = getViewModel()

        viewModel.loadingState.test {
            assertTrue(awaitItem().isLoading())
            viewModel.onAppLaunch()
            advanceUntilIdle()

            val states = cancelAndConsumeRemainingEvents()
                .filterIsInstance<Event.Item<FeedUpdateStatus>>()
                .map { it.value }
            assertTrue(states.dropLast(1).all { it.isLoading() }, "Left loading before the fetch ended: $states")
            assertIs<FinishedFeedUpdateStatus>(states.last())
        }
        assertTrue(viewModel.feedState.value.isEmpty())
    }

    @Test
    fun `loading state finishes on launch when refresh on launch is disabled`() = runTest(testDispatcher) {
        settingsRepository.setRefreshFeedsOnLaunch(false)
        insertFeedSources(createFeedSource(id = "source-1", title = "Source 1"))

        val viewModel = getViewModel()
        assertTrue(viewModel.loadingState.value.isLoading())

        viewModel.onAppLaunch()
        advanceUntilIdle()

        assertEquals(0, fakeRssParser.callCount)
        assertIs<FinishedFeedUpdateStatus>(viewModel.loadingState.value)
    }

    @Test
    fun `getNewFeeds skips fetch on first launch when disabled`() = runTest(testDispatcher) {
        settingsRepository.setRefreshFeedsOnLaunch(false)
        val feedSource = createFeedSource(id = "source-1", title = "Source 1")
        insertFeedSources(feedSource)
        fakeRssParser.setChannel(feedSource.url, createChannel(title = "Feed", link = "https://example.com"))

        val viewModel = getViewModel()

        viewModel.getNewFeeds(isFirstLaunch = true)
        advanceUntilIdle()

        assertEquals(0, fakeRssParser.callCount)
        assertTrue(viewModel.feedState.value.isEmpty())
    }

    @Test
    fun `getNewFeeds fetches on first launch when enabled`() = runTest(testDispatcher) {
        settingsRepository.setRefreshFeedsOnLaunch(true)
        val feedSource = createFeedSource(id = "source-1", title = "Source 1")
        insertFeedSources(feedSource)
        fakeRssParser.setChannel(feedSource.url, createChannel(title = "Feed", link = "https://example.com"))

        val viewModel = getViewModel()

        viewModel.getNewFeeds(isFirstLaunch = true)
        advanceUntilIdle()

        assertEquals(1, fakeRssParser.callCount)
    }

    @Test
    fun `getNewFeeds fetches when not first launch even if disabled`() = runTest(testDispatcher) {
        settingsRepository.setRefreshFeedsOnLaunch(false)
        val feedSource = createFeedSource(id = "source-1", title = "Source 1")
        insertFeedSources(feedSource)
        fakeRssParser.setChannel(feedSource.url, createChannel(title = "Feed", link = "https://example.com"))

        val viewModel = getViewModel()

        viewModel.getNewFeeds()
        advanceUntilIdle()

        assertEquals(1, fakeRssParser.callCount)
    }

    @Test
    fun `markAsReadOnScroll does nothing when disabled`() = runTest(testDispatcher) {
        settingsRepository.setMarkFeedAsReadWhenScrolling(false)
        val feedSource = createFeedSource(id = "source-1", title = "Source 1")
        insertFeedSources(feedSource)
        val items = listOf(
            buildFeedItem(id = "item-1", title = "Item 1", pubDateMillis = 2000, source = feedSource),
            buildFeedItem(id = "item-2", title = "Item 2", pubDateMillis = 1000, source = feedSource),
        )
        databaseHelper.insertFeedItems(items, lastSyncTimestamp = 0)

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.onVisibleFeedItemsChanged(
            listOf(
                VisibleFeedItem(id = "item-1", index = 0),
                VisibleFeedItem(id = "item-2", index = 1),
            ),
        )
        viewModel.onVisibleFeedItemsChanged(
            listOf(
                VisibleFeedItem(id = "item-2", index = 1),
            ),
        )
        advanceUntilIdle()

        val dbItems = getDbItems()
        assertTrue(dbItems.all { it.is_read.not() })
    }

    @Test
    fun `markAsReadOnScroll resets when setting is toggled off and on`() = runTest(testDispatcher) {
        settingsRepository.setMarkFeedAsReadWhenScrolling(true)
        val feedSource = createFeedSource(id = "source-1", title = "Source 1")
        insertFeedSources(feedSource)
        val items = listOf(
            buildFeedItem(id = "item-1", title = "Item 1", pubDateMillis = 4000, source = feedSource),
            buildFeedItem(id = "item-2", title = "Item 2", pubDateMillis = 3000, source = feedSource),
            buildFeedItem(id = "item-3", title = "Item 3", pubDateMillis = 2000, source = feedSource),
            buildFeedItem(id = "item-4", title = "Item 4", pubDateMillis = 1000, source = feedSource),
        )
        databaseHelper.insertFeedItems(items, lastSyncTimestamp = 0)

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.onVisibleFeedItemsChanged(
            listOf(
                VisibleFeedItem(id = "item-1", index = 0),
                VisibleFeedItem(id = "item-2", index = 1),
            ),
        )

        settingsRepository.setMarkFeedAsReadWhenScrolling(false)
        viewModel.onVisibleFeedItemsChanged(
            listOf(
                VisibleFeedItem(id = "item-3", index = 2),
            ),
        )

        settingsRepository.setMarkFeedAsReadWhenScrolling(true)
        viewModel.onVisibleFeedItemsChanged(
            listOf(
                VisibleFeedItem(id = "item-4", index = 3),
            ),
        )
        advanceUntilIdle()

        val dbItems = getDbItems()
        assertTrue(dbItems.all { it.is_read.not() })
    }

    @Test
    fun `markAsReadOnScroll still tracks visible items while loading`() = runTest(testDispatcher) {
        settingsRepository.setMarkFeedAsReadWhenScrolling(true)
        val feedSource = createFeedSource(id = "source-1", title = "Source 1")
        insertFeedSources(feedSource)
        val items = listOf(
            buildFeedItem(id = "item-1", title = "Item 1", pubDateMillis = 2000, source = feedSource),
            buildFeedItem(id = "item-2", title = "Item 2", pubDateMillis = 1000, source = feedSource),
        )
        databaseHelper.insertFeedItems(items, lastSyncTimestamp = 0)

        val viewModel = getViewModel()
        advanceUntilIdle()

        feedStateRepository.emitUpdateStatus(StartedFeedUpdateStatus)

        viewModel.onVisibleFeedItemsChanged(
            listOf(
                VisibleFeedItem(id = "item-1", index = 0),
                VisibleFeedItem(id = "item-2", index = 1),
            ),
        )
        viewModel.onVisibleFeedItemsChanged(
            listOf(
                VisibleFeedItem(id = "item-2", index = 1),
            ),
        )
        advanceTimeBy(2.seconds)
        advanceUntilIdle()

        val dbItems = getDbItems()
        val readIds = dbItems.filter { it.is_read }.map { it.url_hash }.toSet()
        assertEquals(setOf("item-1"), readIds)
    }

    @Test
    fun `markAsReadOnScroll marks range and ignores lower index`() = runTest(testDispatcher) {
        settingsRepository.setMarkFeedAsReadWhenScrolling(true)
        val feedSource = createFeedSource(id = "source-1", title = "Source 1")
        insertFeedSources(feedSource)
        val items = listOf(
            buildFeedItem(id = "item-1", title = "Item 1", pubDateMillis = 3000, source = feedSource),
            buildFeedItem(id = "item-2", title = "Item 2", pubDateMillis = 2000, source = feedSource),
            buildFeedItem(id = "item-3", title = "Item 3", pubDateMillis = 1000, source = feedSource),
        )
        databaseHelper.insertFeedItems(items, lastSyncTimestamp = 0)

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.onVisibleFeedItemsChanged(
            listOf(
                VisibleFeedItem(id = "item-1", index = 0),
                VisibleFeedItem(id = "item-2", index = 1),
            ),
        )
        viewModel.onVisibleFeedItemsChanged(
            listOf(
                VisibleFeedItem(id = "item-3", index = 2),
            ),
        )
        advanceUntilIdle()

        viewModel.onVisibleFeedItemsChanged(
            listOf(
                VisibleFeedItem(id = "item-1", index = 0),
            ),
        )
        advanceUntilIdle()

        val dbItems = getDbItems()
        val readIds = dbItems.filter { it.is_read }.map { it.url_hash }.toSet()
        assertEquals(setOf("item-1", "item-2"), readIds)
    }

    @Test
    fun `markAsReadOnScroll keeps items from keep-unread feeds unread`() = runTest(testDispatcher) {
        settingsRepository.setMarkFeedAsReadWhenScrolling(true)
        val feedSource = createFeedSource(id = "source-1", title = "Source 1")
        val keepUnreadSource = createFeedSource(id = "source-2", title = "Source 2")
        insertFeedSources(feedSource, keepUnreadSource)
        databaseHelper.setKeepUnreadOnScroll(keepUnreadSource.id, true)
        val items = listOf(
            buildFeedItem(id = "item-1", title = "Item 1", pubDateMillis = 3000, source = feedSource),
            buildFeedItem(id = "item-2", title = "Item 2", pubDateMillis = 2000, source = keepUnreadSource),
            buildFeedItem(id = "item-3", title = "Item 3", pubDateMillis = 1000, source = feedSource),
        )
        databaseHelper.insertFeedItems(items, lastSyncTimestamp = 0)

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.onVisibleFeedItemsChanged(
            listOf(
                VisibleFeedItem(id = "item-1", index = 0),
                VisibleFeedItem(id = "item-2", index = 1),
            ),
        )
        viewModel.onVisibleFeedItemsChanged(
            listOf(
                VisibleFeedItem(id = "item-3", index = 2),
            ),
        )
        advanceUntilIdle()

        val readIds = getDbItems().filter { it.is_read }.map { it.url_hash }.toSet()
        assertEquals(setOf("item-1"), readIds)
    }

    @Test
    fun `markAsReadOnScroll accumulates observed items while debounce is pending`() = runTest(testDispatcher) {
        settingsRepository.setMarkFeedAsReadWhenScrolling(true)
        val feedSource = createFeedSource(id = "source-1", title = "Source 1")
        insertFeedSources(feedSource)
        val items = (1..5).map { index ->
            buildFeedItem(
                id = "item-$index",
                title = "Item $index",
                pubDateMillis = (6000 - index).toLong(),
                source = feedSource,
            )
        }
        databaseHelper.insertFeedItems(items, lastSyncTimestamp = 0)

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.onVisibleFeedItemsChanged(
            listOf(
                VisibleFeedItem(id = "item-1", index = 0),
                VisibleFeedItem(id = "item-2", index = 1),
            ),
        )
        viewModel.onVisibleFeedItemsChanged(
            listOf(
                VisibleFeedItem(id = "item-2", index = 1),
                VisibleFeedItem(id = "item-3", index = 2),
            ),
        )
        advanceTimeBy(1.seconds)

        assertTrue(getDbItems().all { it.is_read.not() })
        assertTrue(viewModel.feedState.value.first { it.id == "item-1" }.isRead)
        assertTrue(viewModel.feedState.value.first { it.id == "item-2" }.isRead.not())

        viewModel.onVisibleFeedItemsChanged(
            listOf(
                VisibleFeedItem(id = "item-3", index = 2),
                VisibleFeedItem(id = "item-4", index = 3),
            ),
        )
        advanceTimeBy(2.seconds)
        advanceUntilIdle()

        val readIds = getDbItems().filter { it.is_read }.map { it.url_hash }.toSet()
        assertEquals(setOf("item-1", "item-2"), readIds)
    }

    @Test
    fun `markAsRead flushes pending scroll read items before resetting tracker`() = runTest(testDispatcher) {
        settingsRepository.setMarkFeedAsReadWhenScrolling(true)
        val feedSource = createFeedSource(id = "source-1", title = "Source 1")
        insertFeedSources(feedSource)
        val items = (1..4).map { index ->
            buildFeedItem(
                id = "item-$index",
                title = "Item $index",
                pubDateMillis = (5000 - index).toLong(),
                source = feedSource,
            )
        }
        databaseHelper.insertFeedItems(items, lastSyncTimestamp = 0)

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.onVisibleFeedItemsChanged(
            listOf(
                VisibleFeedItem(id = "item-1", index = 0),
                VisibleFeedItem(id = "item-2", index = 1),
            ),
        )
        viewModel.onVisibleFeedItemsChanged(
            listOf(
                VisibleFeedItem(id = "item-2", index = 1),
                VisibleFeedItem(id = "item-3", index = 2),
            ),
        )
        advanceTimeBy(1.seconds)

        viewModel.markAsRead(feedItemId = "item-3")
        advanceUntilIdle()

        val readIds = getDbItems().filter { it.is_read }.map { it.url_hash }.toSet()
        assertEquals(setOf("item-1", "item-3"), readIds)
    }

    @Test
    fun `markAsRead flushes pending scroll read items after list version changes`() = runTest(testDispatcher) {
        settingsRepository.setMarkFeedAsReadWhenScrolling(true)
        settingsRepository.setShowReadArticlesTimeline(true)
        val feedSource = createFeedSource(id = "source-1", title = "Source 1")
        insertFeedSources(feedSource)
        val items = (1..4).map { index ->
            buildFeedItem(
                id = "item-$index",
                title = "Item $index",
                pubDateMillis = (5000 - index).toLong(),
                source = feedSource,
            )
        }
        databaseHelper.insertFeedItems(items, lastSyncTimestamp = 0)

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.onVisibleFeedItemsChanged(
            listOf(
                VisibleFeedItem(id = "item-1", index = 0),
                VisibleFeedItem(id = "item-2", index = 1),
            ),
        )
        viewModel.onVisibleFeedItemsChanged(
            listOf(
                VisibleFeedItem(id = "item-2", index = 1),
                VisibleFeedItem(id = "item-3", index = 2),
            ),
        )

        databaseHelper.updateReadStatus(FeedItemId("item-4"), isRead = true)
        feedStateRepository.getFeeds()
        advanceUntilIdle()

        viewModel.markAsRead(feedItemId = "item-3")
        advanceUntilIdle()

        val readIds = getDbItems().filter { it.is_read }.map { it.url_hash }.toSet()
        assertEquals(setOf("item-1", "item-3", "item-4"), readIds)
    }

    @Test
    fun `markAsRead keeps pending scroll ids after new items are inserted without marking new items`() =
        runTest(testDispatcher) {
            settingsRepository.setMarkFeedAsReadWhenScrolling(true)
            val feedSource = createFeedSource(id = "source-1", title = "Source 1")
            insertFeedSources(feedSource)
            val items = (1..4).map { index ->
                buildFeedItem(
                    id = "item-$index",
                    title = "Item $index",
                    pubDateMillis = (5000 - index).toLong(),
                    source = feedSource,
                )
            }
            databaseHelper.insertFeedItems(items, lastSyncTimestamp = 0)

            val viewModel = getViewModel()
            advanceUntilIdle()

            viewModel.onVisibleFeedItemsChanged(
                listOf(
                    VisibleFeedItem(id = "item-1", index = 0),
                    VisibleFeedItem(id = "item-2", index = 1),
                ),
            )
            viewModel.onVisibleFeedItemsChanged(
                listOf(
                    VisibleFeedItem(id = "item-2", index = 1),
                    VisibleFeedItem(id = "item-3", index = 2),
                ),
            )

            databaseHelper.insertFeedItems(
                listOf(
                    buildFeedItem(
                        id = "new-item",
                        title = "New Item",
                        pubDateMillis = 6000,
                        source = feedSource,
                    ),
                ),
                lastSyncTimestamp = 0,
            )
            feedStateRepository.getFeeds()
            advanceUntilIdle()

            viewModel.markAsRead(feedItemId = "item-3")
            advanceUntilIdle()

            val readIds = getDbItems().filter { it.is_read }.map { it.url_hash }.toSet()
            assertEquals(setOf("item-1", "item-3"), readIds)
        }

    @Test
    fun `markAsRead flushes passed items but not current visible row before opening article`() =
        runTest(testDispatcher) {
            settingsRepository.setMarkFeedAsReadWhenScrolling(true)
            val feedSource = createFeedSource(id = "source-1", title = "Source 1")
            insertFeedSources(feedSource)
            val items = (1..6).map { index ->
                buildFeedItem(
                    id = "item-$index",
                    title = "Item $index",
                    pubDateMillis = (7000 - index).toLong(),
                    source = feedSource,
                )
            }
            databaseHelper.insertFeedItems(items, lastSyncTimestamp = 0)

            val viewModel = getViewModel()
            advanceUntilIdle()

            viewModel.onVisibleFeedItemsChanged(
                listOf(
                    VisibleFeedItem(id = "item-1", index = 0),
                    VisibleFeedItem(id = "item-2", index = 1),
                ),
            )
            viewModel.onVisibleFeedItemsChanged(
                listOf(
                    VisibleFeedItem(id = "item-4", index = 3),
                    VisibleFeedItem(id = "item-5", index = 4),
                ),
            )

            viewModel.markAsRead(feedItemId = "item-5")
            advanceUntilIdle()

            val readIds = getDbItems().filter { it.is_read }.map { it.url_hash }.toSet()
            assertEquals(setOf("item-1", "item-2", "item-3", "item-5"), readIds)
        }

    @Test
    fun `refreshFeeds flushes pending scroll read items before resetting tracker`() =
        runTest(testDispatcher) {
            settingsRepository.setMarkFeedAsReadWhenScrolling(true)
            val feedSource = createFeedSource(id = "source-1", title = "Source 1")
            insertFeedSources(feedSource)
            val items = (1..4).map { index ->
                buildFeedItem(
                    id = "item-$index",
                    title = "Item $index",
                    pubDateMillis = (5000 - index).toLong(),
                    source = feedSource,
                )
            }
            databaseHelper.insertFeedItems(items, lastSyncTimestamp = 0)
            fakeRssParser.setChannel(
                feedSource.url,
                createChannel(title = "Feed", link = "https://example.com"),
            )

            val viewModel = getViewModel()
            advanceUntilIdle()

            viewModel.onVisibleFeedItemsChanged(
                listOf(
                    VisibleFeedItem(id = "item-1", index = 0),
                    VisibleFeedItem(id = "item-2", index = 1),
                ),
            )
            viewModel.onVisibleFeedItemsChanged(
                listOf(
                    VisibleFeedItem(id = "item-2", index = 1),
                    VisibleFeedItem(id = "item-3", index = 2),
                ),
            )
            advanceTimeBy(1.seconds)

            assertTrue(getDbItems().all { it.is_read.not() })

            viewModel.refreshFeeds()
            advanceUntilIdle()

            val readIds = getDbItems().filter { it.is_read }.map { it.url_hash }.toSet()
            assertEquals(setOf("item-1"), readIds)
        }

    @Test
    fun `onFeedFilterSelected flushes pending scroll read items before resetting tracker`() =
        runTest(testDispatcher) {
            settingsRepository.setMarkFeedAsReadWhenScrolling(true)
            val feedSource = createFeedSource(id = "source-1", title = "Source 1")
            insertFeedSources(feedSource)
            val items = (1..4).map { index ->
                buildFeedItem(
                    id = "item-$index",
                    title = "Item $index",
                    pubDateMillis = (5000 - index).toLong(),
                    source = feedSource,
                )
            }
            databaseHelper.insertFeedItems(items, lastSyncTimestamp = 0)

            val viewModel = getViewModel()
            advanceUntilIdle()

            viewModel.onVisibleFeedItemsChanged(
                listOf(
                    VisibleFeedItem(id = "item-1", index = 0),
                    VisibleFeedItem(id = "item-2", index = 1),
                ),
            )
            viewModel.onVisibleFeedItemsChanged(
                listOf(
                    VisibleFeedItem(id = "item-2", index = 1),
                    VisibleFeedItem(id = "item-3", index = 2),
                ),
            )
            advanceTimeBy(1.seconds)

            assertTrue(getDbItems().all { it.is_read.not() })

            viewModel.onFeedFilterSelected(FeedFilter.Bookmarks)
            advanceUntilIdle()

            val readIds = getDbItems().filter { it.is_read }.map { it.url_hash }.toSet()
            assertEquals(setOf("item-1"), readIds)
        }

    @Test
    fun `markAsReadOnScroll keeps extending debounce and marks all accumulated observed items`() =
        runTest(testDispatcher) {
            settingsRepository.setMarkFeedAsReadWhenScrolling(true)
            val feedSource = createFeedSource(id = "source-1", title = "Source 1")
            insertFeedSources(feedSource)
            val items = (1..6).map { index ->
                buildFeedItem(
                    id = "item-$index",
                    title = "Item $index",
                    pubDateMillis = (7000 - index).toLong(),
                    source = feedSource,
                )
            }
            databaseHelper.insertFeedItems(items, lastSyncTimestamp = 0)

            val viewModel = getViewModel()
            advanceUntilIdle()

            viewModel.onVisibleFeedItemsChanged(
                listOf(
                    VisibleFeedItem(id = "item-1", index = 0),
                    VisibleFeedItem(id = "item-2", index = 1),
                ),
            )
            viewModel.onVisibleFeedItemsChanged(
                listOf(
                    VisibleFeedItem(id = "item-2", index = 1),
                    VisibleFeedItem(id = "item-3", index = 2),
                ),
            )
            advanceTimeBy(1.seconds)
            viewModel.onVisibleFeedItemsChanged(
                listOf(
                    VisibleFeedItem(id = "item-3", index = 2),
                    VisibleFeedItem(id = "item-4", index = 3),
                ),
            )
            advanceTimeBy(1.seconds)
            viewModel.onVisibleFeedItemsChanged(
                listOf(
                    VisibleFeedItem(id = "item-4", index = 3),
                    VisibleFeedItem(id = "item-5", index = 4),
                ),
            )
            advanceTimeBy(1.seconds)

            assertTrue(getDbItems().all { it.is_read.not() })

            advanceTimeBy(1.seconds)
            advanceUntilIdle()

            val readIds = getDbItems().filter { it.is_read }.map { it.url_hash }.toSet()
            assertEquals(setOf("item-1", "item-2", "item-3"), readIds)
        }

    @Test
    fun `markAsReadOnScroll keeps pending batch when list version changes before debounce fires`() =
        runTest(testDispatcher) {
            settingsRepository.setMarkFeedAsReadWhenScrolling(true)
            settingsRepository.setShowReadArticlesTimeline(true)
            val feedSource = createFeedSource(id = "source-1", title = "Source 1")
            insertFeedSources(feedSource)
            val items = (1..4).map { index ->
                buildFeedItem(
                    id = "item-$index",
                    title = "Item $index",
                    pubDateMillis = (5000 - index).toLong(),
                    source = feedSource,
                )
            }
            databaseHelper.insertFeedItems(items, lastSyncTimestamp = 0)

            val viewModel = getViewModel()
            advanceUntilIdle()

            viewModel.onVisibleFeedItemsChanged(
                listOf(
                    VisibleFeedItem(id = "item-1", index = 0),
                    VisibleFeedItem(id = "item-2", index = 1),
                ),
            )
            viewModel.onVisibleFeedItemsChanged(
                listOf(
                    VisibleFeedItem(id = "item-2", index = 1),
                    VisibleFeedItem(id = "item-3", index = 2),
                ),
            )
            advanceTimeBy(1.seconds)

            databaseHelper.updateReadStatus(FeedItemId("item-4"), isRead = true)
            feedStateRepository.getFeeds()

            advanceTimeBy(2.seconds)
            advanceUntilIdle()

            val readIds = getDbItems().filter { it.is_read }.map { it.url_hash }.toSet()
            assertEquals(setOf("item-1", "item-4"), readIds)
        }

    @Test
    fun `markAsReadOnScroll keeps pending batch when pagination appends before debounce fires`() =
        runTest(testDispatcher) {
            settingsRepository.setMarkFeedAsReadWhenScrolling(true)
            val feedSource = createFeedSource(id = "source-1", title = "Source 1")
            insertFeedSources(feedSource)
            val items = (1..80).map { index ->
                buildFeedItem(
                    id = "item-$index",
                    title = "Item $index",
                    pubDateMillis = (100000 - index).toLong(),
                    source = feedSource,
                )
            }
            databaseHelper.insertFeedItems(items, lastSyncTimestamp = 0)

            val viewModel = getViewModel()
            advanceUntilIdle()

            viewModel.onVisibleFeedItemsChanged(
                listOf(
                    VisibleFeedItem(id = "item-1", index = 0),
                    VisibleFeedItem(id = "item-2", index = 1),
                ),
            )
            viewModel.onVisibleFeedItemsChanged(
                listOf(
                    VisibleFeedItem(id = "item-2", index = 1),
                    VisibleFeedItem(id = "item-3", index = 2),
                ),
            )
            advanceTimeBy(1.seconds)

            viewModel.requestNewFeedsPage()
            runCurrent()

            assertEquals(80, viewModel.feedState.value.size)

            advanceTimeBy(2.seconds)
            advanceUntilIdle()

            val readIds = getDbItems().filter { it.is_read }.map { it.url_hash }.toSet()
            assertEquals(setOf("item-1"), readIds)
        }

    @Test
    fun `onVisibleFeedItemsChanged keeps read items in place when auto hide is saved`() =
        runTest(testDispatcher) {
            settingsRepository.setMarkFeedAsReadWhenScrolling(true)
            settingsRepository.setHideReadItems(true)
            val feedSource = createFeedSource(id = "source-1", title = "Source 1")
            insertFeedSources(feedSource)
            val items = listOf(
                buildFeedItem(id = "item-1", title = "Item 1", pubDateMillis = 3000, source = feedSource),
                buildFeedItem(id = "item-2", title = "Item 2", pubDateMillis = 2000, source = feedSource),
                buildFeedItem(id = "item-3", title = "Item 3", pubDateMillis = 1000, source = feedSource),
            )
            databaseHelper.insertFeedItems(items, lastSyncTimestamp = 0)

            val viewModel = getViewModel()
            advanceUntilIdle()

            viewModel.onVisibleFeedItemsChanged(
                listOf(
                    VisibleFeedItem(id = "item-1", index = 0),
                    VisibleFeedItem(id = "item-2", index = 1),
                ),
            )
            viewModel.onVisibleFeedItemsChanged(
                listOf(
                    VisibleFeedItem(id = "item-3", index = 2),
                ),
            )
            assertEquals(listOf("item-1", "item-2", "item-3"), viewModel.feedState.value.map { it.id })
            assertTrue(viewModel.feedState.value.take(2).all { it.isRead })
            advanceUntilIdle()
            viewModel.onVisibleFeedItemsChanged(
                listOf(VisibleFeedItem(id = "item-3", index = 2)),
            )
            advanceUntilIdle()

            val readIds = getDbItems().filter { it.is_read }.map { it.url_hash }.toSet()
            assertEquals(setOf("item-1", "item-2"), readIds)
            assertEquals(listOf("item-1", "item-2", "item-3"), viewModel.feedState.value.map { it.id })

            feedStateRepository.getFeeds()
            assertEquals(listOf("item-3"), viewModel.feedState.value.map { it.id })
        }

    @Test
    fun `onVisibleFeedItemsChanged resets after list version changes without first or last item changing`() =
        runTest(testDispatcher) {
            settingsRepository.setMarkFeedAsReadWhenScrolling(true)
            settingsRepository.setShowReadArticlesTimeline(true)
            val feedSource = createFeedSource(id = "source-1", title = "Source 1")
            insertFeedSources(feedSource)
            val items = listOf(
                buildFeedItem(id = "item-1", title = "Item 1", pubDateMillis = 5000, source = feedSource),
                buildFeedItem(id = "item-2", title = "Item 2", pubDateMillis = 4000, source = feedSource),
                buildFeedItem(id = "item-3", title = "Item 3", pubDateMillis = 3000, source = feedSource),
                buildFeedItem(id = "item-4", title = "Item 4", pubDateMillis = 2000, source = feedSource),
                buildFeedItem(id = "item-5", title = "Item 5", pubDateMillis = 1000, source = feedSource),
            )
            databaseHelper.insertFeedItems(items, lastSyncTimestamp = 0)

            val viewModel = getViewModel()
            advanceUntilIdle()

            viewModel.onVisibleFeedItemsChanged(
                listOf(
                    VisibleFeedItem(id = "item-1", index = 0),
                    VisibleFeedItem(id = "item-2", index = 1),
                ),
            )

            databaseHelper.updateReadStatus(FeedItemId("item-3"), isRead = true)
            feedStateRepository.getFeeds()
            advanceUntilIdle()

            viewModel.onVisibleFeedItemsChanged(
                listOf(
                    VisibleFeedItem(id = "item-3", index = 2),
                    VisibleFeedItem(id = "item-4", index = 3),
                ),
            )
            advanceUntilIdle()

            val readIds = getDbItems().filter { it.is_read }.map { it.url_hash }.toSet()
            assertEquals(setOf("item-3"), readIds)
        }

    @Test
    fun `requestNewFeedsPage loads more items`() = runTest(testDispatcher) {
        val feedSource = createFeedSource(id = "source-1", title = "Source 1")
        insertFeedSources(feedSource)
        val items = (1..80).map { index ->
            buildFeedItem(
                id = "item-$index",
                title = "Item $index",
                pubDateMillis = 1000L + index,
                source = feedSource,
            )
        }
        databaseHelper.insertFeedItems(items, lastSyncTimestamp = 0)

        val viewModel = getViewModel()
        advanceUntilIdle()

        assertEquals(40, viewModel.feedState.value.size)

        viewModel.requestNewFeedsPage()
        advanceUntilIdle()

        assertEquals(80, viewModel.feedState.value.size)
    }

    @Test
    fun `show new articles publishes latest snapshot and bumps refresh trigger`() = runTest(testDispatcher) {
        val feedSource = createFeedSource(id = "source-1", title = "Source 1")
        insertFeedSources(feedSource)
        databaseHelper.insertFeedItems(
            listOf(buildFeedItem(id = "existing", title = "Existing", pubDateMillis = 1, source = feedSource)),
            lastSyncTimestamp = 0,
        )
        val viewModel = getViewModel()
        advanceUntilIdle()
        databaseHelper.insertFeedItems(
            listOf(buildFeedItem(id = "new-item", title = "New", pubDateMillis = 2, source = feedSource)),
            lastSyncTimestamp = 0,
        )
        feedStateRepository.refreshPendingNewArticlesCount()

        viewModel.refreshTriggerState.test {
            assertEquals(0, awaitItem())

            viewModel.onShowNewArticlesClicked()

            assertEquals(1, awaitItem())
            assertEquals(setOf("existing", "new-item"), viewModel.feedState.value.map { it.id }.toSet())
            assertEquals(0, viewModel.pendingNewArticlesState.value)
        }
    }

    @Test
    fun `returning to top applies the deferred feed update`() = runTest(testDispatcher) {
        val feedSource = createFeedSource(id = "source-1", title = "Source 1")
        insertFeedSources(feedSource)
        databaseHelper.insertFeedItems(
            listOf(buildFeedItem(id = "existing", title = "Existing", pubDateMillis = 1, source = feedSource)),
            lastSyncTimestamp = 0,
        )
        val viewModel = getViewModel()
        advanceUntilIdle()
        viewModel.onFeedListScrolledAwayFromTopChanged(true)
        databaseHelper.insertFeedItems(
            listOf(buildFeedItem(id = "new-item", title = "New", pubDateMillis = 2, source = feedSource)),
            lastSyncTimestamp = 0,
        )
        feedStateRepository.publishFetchedFeeds()

        assertEquals(listOf("existing"), viewModel.feedState.value.map { it.id })
        assertEquals(1, viewModel.pendingNewArticlesState.value)

        viewModel.onFeedListScrolledAwayFromTopChanged(false)
        advanceUntilIdle()

        assertEquals(setOf("existing", "new-item"), viewModel.feedState.value.map { it.id }.toSet())
        assertEquals(0, viewModel.pendingNewArticlesState.value)
    }

    @Test
    fun `markAllRead updates state and database`() = runTest(testDispatcher) {
        val feedSource = createFeedSource(id = "source-1", title = "Source 1")
        insertFeedSources(feedSource)
        val items = listOf(
            buildFeedItem(id = "item-1", title = "Item 1", pubDateMillis = 2000, source = feedSource),
            buildFeedItem(id = "item-2", title = "Item 2", pubDateMillis = 1000, source = feedSource),
        )
        databaseHelper.insertFeedItems(items, lastSyncTimestamp = 0)

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.feedOperationState.test {
            assertEquals(FeedOperation.None, awaitItem())

            viewModel.markAllRead(FeedFilter.Timeline)
            assertEquals(FeedOperation.MarkingAllRead, awaitItem())
            assertEquals(FeedOperation.None, awaitItem())
        }

        val dbItems = getDbItems()
        assertTrue(dbItems.all { it.is_read })
    }

    @Test
    fun `markAllRead in Bookmarks marks saved articles read and preserves other unread articles`() =
        runTest(testDispatcher) {
            val source = createFeedSource(id = "source-1", title = "Source 1")
            insertFeedSources(source)
            databaseHelper.insertFeedItems(
                listOf(
                    buildFeedItem("saved-unread", "Saved unread", 3L, source),
                    buildFeedItem("saved-read", "Saved read", 2L, source),
                    buildFeedItem("other-unread", "Other unread", 1L, source),
                ),
                lastSyncTimestamp = 0,
            )
            databaseHelper.updateBookmarkStatus(FeedItemId("saved-unread"), isBookmarked = true)
            databaseHelper.updateBookmarkStatus(FeedItemId("saved-read"), isBookmarked = true)
            databaseHelper.updateReadStatus(FeedItemId("saved-read"), isRead = true)

            val viewModel = getViewModel()
            advanceUntilIdle()
            viewModel.onFeedFilterSelected(FeedFilter.Bookmarks)
            advanceUntilIdle()

            viewModel.markAllRead(FeedFilter.Bookmarks)
            advanceUntilIdle()

            val items = getDbItems().associateBy { it.url_hash }
            assertTrue(items.getValue("saved-unread").is_read)
            assertTrue(items.getValue("saved-read").is_read)
            assertFalse(items.getValue("other-unread").is_read)
            assertEquals(setOf("saved-unread", "saved-read"), viewModel.feedState.value.map { it.id }.toSet())
            assertTrue(viewModel.feedState.value.all { it.isRead && it.isBookmarked })
        }

    @Test
    fun `markAllReadForFeedSource marks only that source as read`() = runTest(testDispatcher) {
        val sourceOne = createFeedSource(id = "source-1", title = "Source 1")
        val sourceTwo = createFeedSource(id = "source-2", title = "Source 2")
        insertFeedSources(sourceOne, sourceTwo)
        databaseHelper.insertFeedItems(
            listOf(
                buildFeedItem(id = "item-1", title = "Item 1", pubDateMillis = 2000, source = sourceOne),
                buildFeedItem(id = "item-2", title = "Item 2", pubDateMillis = 1000, source = sourceTwo),
            ),
            lastSyncTimestamp = 0,
        )

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.feedOperationState.test {
            assertEquals(FeedOperation.None, awaitItem())

            viewModel.markAllReadForFeedSource(sourceOne)
            assertEquals(FeedOperation.MarkingAllRead, awaitItem())
            assertEquals(FeedOperation.None, awaitItem())
        }

        assertTrue(getDbItems(FeedFilter.Source(sourceOne)).all { it.is_read })
        assertTrue(getDbItems(FeedFilter.Source(sourceTwo)).none { it.is_read })
    }

    @Test
    fun `markAllReadForCategory marks only that category as read`() = runTest(testDispatcher) {
        val techCategory = FeedSourceCategory(id = "category-1", title = "Tech")
        val newsCategory = FeedSourceCategory(id = "category-2", title = "News")
        val techSource = createFeedSource(id = "source-1", title = "Source 1", category = techCategory)
        val newsSource = createFeedSource(id = "source-2", title = "Source 2", category = newsCategory)
        insertFeedSources(techSource, newsSource)
        databaseHelper.insertFeedItems(
            listOf(
                buildFeedItem(id = "item-1", title = "Item 1", pubDateMillis = 2000, source = techSource),
                buildFeedItem(id = "item-2", title = "Item 2", pubDateMillis = 1000, source = newsSource),
            ),
            lastSyncTimestamp = 0,
        )

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.feedOperationState.test {
            assertEquals(FeedOperation.None, awaitItem())

            viewModel.markAllReadForCategory(techCategory)
            assertEquals(FeedOperation.MarkingAllRead, awaitItem())
            assertEquals(FeedOperation.None, awaitItem())
        }

        assertTrue(getDbItems(FeedFilter.Category(techCategory)).all { it.is_read })
        assertTrue(getDbItems(FeedFilter.Category(newsCategory)).none { it.is_read })
    }

    @Test
    fun `deleteAllFeedsInCategory by id deletes only that category feeds`() = runTest(testDispatcher) {
        val techCategory = FeedSourceCategory(id = "category-1", title = "Tech")
        val newsCategory = FeedSourceCategory(id = "category-2", title = "News")
        val techSource = createFeedSource(id = "source-1", title = "Source 1", category = techCategory)
        val newsSource = createFeedSource(id = "source-2", title = "Source 2", category = newsCategory)
        insertFeedSources(techSource, newsSource)

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.feedOperationState.test {
            assertEquals(FeedOperation.None, awaitItem())

            viewModel.deleteAllFeedsInCategory(CategoryId(techCategory.id))
            assertEquals(FeedOperation.Deleting, awaitItem())
            assertEquals(FeedOperation.None, awaitItem())
        }

        val remainingSources = databaseHelper.getFeedSources()
        assertEquals(listOf("source-2"), remainingSources.map { it.id })
    }

    @Test
    fun `markAsRead updates database`() = runTest(testDispatcher) {
        val feedSource = createFeedSource(id = "source-1", title = "Source 1")
        insertFeedSources(feedSource)
        val item = buildFeedItem(id = "item-1", title = "Item 1", pubDateMillis = 1000, source = feedSource)
        databaseHelper.insertFeedItems(listOf(item), lastSyncTimestamp = 0)

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.markAsRead(item.id)
        advanceUntilIdle()

        val dbItem = getDbItems().first()
        assertTrue(dbItem.is_read)
    }

    @Test
    fun `markAsRead removes item from feed list when hideReadItems is enabled`() = runTest(testDispatcher) {
        settingsRepository.setMarkFeedAsReadWhenScrolling(false)
        settingsRepository.setHideReadItems(true)
        val feedSource = createFeedSource(id = "source-1", title = "Source 1")
        insertFeedSources(feedSource)
        val items = listOf(
            buildFeedItem(id = "item-1", title = "Item 1", pubDateMillis = 2000, source = feedSource),
            buildFeedItem(id = "item-2", title = "Item 2", pubDateMillis = 1000, source = feedSource),
        )
        databaseHelper.insertFeedItems(items, lastSyncTimestamp = 0)

        val viewModel = getViewModel()
        advanceUntilIdle()

        assertEquals(2, viewModel.feedState.value.size)

        viewModel.markAsRead("item-1")

        assertEquals(1, viewModel.feedState.value.size)
        assertEquals("item-2", viewModel.feedState.value.first().id)

        advanceUntilIdle()

        assertEquals(1, viewModel.feedState.value.size)
        assertEquals("item-2", viewModel.feedState.value.first().id)
    }

    @Test
    fun `markAsRead keeps item in feed list when hideReadItems is disabled`() = runTest(testDispatcher) {
        settingsRepository.setHideReadItems(false)
        val feedSource = createFeedSource(id = "source-1", title = "Source 1")
        insertFeedSources(feedSource)
        val items = listOf(
            buildFeedItem(id = "item-1", title = "Item 1", pubDateMillis = 2000, source = feedSource),
            buildFeedItem(id = "item-2", title = "Item 2", pubDateMillis = 1000, source = feedSource),
        )
        databaseHelper.insertFeedItems(items, lastSyncTimestamp = 0)

        val viewModel = getViewModel()
        advanceUntilIdle()

        assertEquals(2, viewModel.feedState.value.size)

        viewModel.markAsRead("item-1")
        advanceUntilIdle()

        assertEquals(2, viewModel.feedState.value.size)
        assertTrue(viewModel.feedState.value.any { it.id == "item-1" && it.isRead })
    }

    @Test
    fun `saved auto hide does not remove read items while scroll marking is enabled`() = runTest(testDispatcher) {
        settingsRepository.setMarkFeedAsReadWhenScrolling(true)
        settingsRepository.setHideReadItems(true)
        val feedSource = createFeedSource(id = "source-1", title = "Source 1")
        insertFeedSources(feedSource)
        databaseHelper.insertFeedItems(
            listOf(
                buildFeedItem(id = "item-1", title = "Item 1", pubDateMillis = 3000, source = feedSource),
                buildFeedItem(id = "item-2", title = "Item 2", pubDateMillis = 2000, source = feedSource),
                buildFeedItem(id = "item-3", title = "Item 3", pubDateMillis = 1000, source = feedSource),
            ),
            lastSyncTimestamp = 0,
        )

        val viewModel = getViewModel()
        advanceUntilIdle()
        viewModel.markAsRead("item-1")
        advanceUntilIdle()

        assertEquals(listOf("item-1", "item-2", "item-3"), viewModel.feedState.value.map { it.id })
        assertTrue(viewModel.feedState.value.first().isRead)
        assertTrue(getDbItems().first { it.url_hash == "item-1" }.is_read)

        feedStateRepository.updateReadStatus(FeedItemId("item-2"), isRead = true)
        assertEquals(listOf("item-1", "item-2", "item-3"), viewModel.feedState.value.map { it.id })
        assertTrue(viewModel.feedState.value[1].isRead)

        feedStateRepository.markItemsBelowAsRead("item-2")
        assertEquals(listOf("item-1", "item-2", "item-3"), viewModel.feedState.value.map { it.id })
        assertTrue(viewModel.feedState.value.last().isRead)
    }

    @Test
    fun `markAllAboveAsRead removes items from feed list when hideReadItems is enabled`() = runTest(testDispatcher) {
        settingsRepository.setMarkFeedAsReadWhenScrolling(false)
        settingsRepository.setHideReadItems(true)
        val feedSource = createFeedSource(id = "source-1", title = "Source 1")
        insertFeedSources(feedSource)
        val items = listOf(
            buildFeedItem(id = "item-1", title = "Item 1", pubDateMillis = 3000, source = feedSource),
            buildFeedItem(id = "item-2", title = "Item 2", pubDateMillis = 2000, source = feedSource),
            buildFeedItem(id = "item-3", title = "Item 3", pubDateMillis = 1000, source = feedSource),
        )
        databaseHelper.insertFeedItems(items, lastSyncTimestamp = 0)

        val viewModel = getViewModel()
        advanceUntilIdle()

        assertEquals(3, viewModel.feedState.value.size)

        viewModel.markAllAboveAsRead("item-2")
        advanceUntilIdle()

        assertEquals(listOf("item-2", "item-3"), viewModel.feedState.value.map { it.id })
    }

    @Test
    fun `markAllBelowAsRead removes items from feed list when hideReadItems is enabled`() = runTest(testDispatcher) {
        settingsRepository.setMarkFeedAsReadWhenScrolling(false)
        settingsRepository.setHideReadItems(true)
        val feedSource = createFeedSource(id = "source-1", title = "Source 1")
        insertFeedSources(feedSource)
        val items = listOf(
            buildFeedItem(id = "item-1", title = "Item 1", pubDateMillis = 3000, source = feedSource),
            buildFeedItem(id = "item-2", title = "Item 2", pubDateMillis = 2000, source = feedSource),
            buildFeedItem(id = "item-3", title = "Item 3", pubDateMillis = 1000, source = feedSource),
        )
        databaseHelper.insertFeedItems(items, lastSyncTimestamp = 0)

        val viewModel = getViewModel()
        advanceUntilIdle()

        assertEquals(3, viewModel.feedState.value.size)

        viewModel.markAllBelowAsRead("item-2")
        advanceUntilIdle()

        assertEquals(listOf("item-1", "item-2"), viewModel.feedState.value.map { it.id })
    }

    @Test
    fun `markAllAboveAsRead updates database`() = runTest(testDispatcher) {
        val feedSource = createFeedSource(id = "source-1", title = "Source 1")
        insertFeedSources(feedSource)
        val items = listOf(
            buildFeedItem(id = "item-1", title = "Item 1", pubDateMillis = 3000, source = feedSource),
            buildFeedItem(id = "item-2", title = "Item 2", pubDateMillis = 2000, source = feedSource),
            buildFeedItem(id = "item-3", title = "Item 3", pubDateMillis = 1000, source = feedSource),
        )
        databaseHelper.insertFeedItems(items, lastSyncTimestamp = 0)

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.markAllAboveAsRead("item-2")
        advanceUntilIdle()

        val dbItems = getDbItems().associateBy { it.url_hash }
        assertTrue(dbItems.getValue("item-1").is_read)
        assertTrue(dbItems.getValue("item-2").is_read.not())
        assertTrue(dbItems.getValue("item-3").is_read.not())
    }

    @Test
    fun `markAllBelowAsRead updates database`() = runTest(testDispatcher) {
        val feedSource = createFeedSource(id = "source-1", title = "Source 1")
        insertFeedSources(feedSource)
        val items = listOf(
            buildFeedItem(id = "item-1", title = "Item 1", pubDateMillis = 3000, source = feedSource),
            buildFeedItem(id = "item-2", title = "Item 2", pubDateMillis = 2000, source = feedSource),
            buildFeedItem(id = "item-3", title = "Item 3", pubDateMillis = 1000, source = feedSource),
        )
        databaseHelper.insertFeedItems(items, lastSyncTimestamp = 0)

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.markAllBelowAsRead("item-2")
        advanceUntilIdle()

        val dbItems = getDbItems().associateBy { it.url_hash }
        assertTrue(dbItems.getValue("item-1").is_read.not())
        assertTrue(dbItems.getValue("item-2").is_read.not())
        assertTrue(dbItems.getValue("item-3").is_read)
    }

    @Test
    fun `deleteOldFeedItems removes old entries`() = runTest(testDispatcher) {
        val feedSource = createFeedSource(id = "source-1", title = "Source 1")
        insertFeedSources(feedSource)
        val now = Clock.System.now().toEpochMilliseconds()
        val items = listOf(
            buildFeedItem(
                id = "item-old",
                title = "Old",
                pubDateMillis = now - 8.days.inWholeMilliseconds,
                source = feedSource,
            ),
            buildFeedItem(
                id = "item-new",
                title = "New",
                pubDateMillis = now,
                source = feedSource,
            ),
        )
        databaseHelper.insertFeedItems(items, lastSyncTimestamp = 0)

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.feedOperationState.test {
            awaitItem()
            viewModel.deleteOldFeedItems(FeedFilter.Timeline)
            assertEquals(FeedOperation.Deleting, awaitItem())
            assertEquals(FeedOperation.None, awaitItem())
        }

        val dbItems = getDbItems().map { it.url_hash }
        assertEquals(listOf("item-new"), dbItems)
    }

    @Test
    fun `deleteOldFeedItems does nothing for Bookmarks`() = runTest(testDispatcher) {
        val source = createFeedSource(id = "source-1", title = "Source 1")
        insertFeedSources(source)
        val now = Clock.System.now().toEpochMilliseconds()
        databaseHelper.insertFeedItems(
            listOf(buildFeedItem("item-old", "Old", now - 8.days.inWholeMilliseconds, source)),
            lastSyncTimestamp = 0,
        )

        val viewModel = getViewModel()
        advanceUntilIdle()
        viewModel.deleteOldFeedItems(FeedFilter.Bookmarks)
        advanceUntilIdle()

        assertEquals(listOf("item-old"), getDbItems(FeedFilter.Source(source)).map { it.url_hash })
    }

    @Test
    fun `markAllRead uses the passed filter instead of the selected one`() = runTest(testDispatcher) {
        val (categoryA, categoryB) = insertTwoCategorySources()

        val viewModel = getViewModel()
        advanceUntilIdle()
        viewModel.onFeedFilterSelected(FeedFilter.Category(categoryB))
        advanceUntilIdle()

        viewModel.markAllRead(FeedFilter.Category(categoryA))
        advanceUntilIdle()

        assertTrue(getDbItems(FeedFilter.Category(categoryA)).all { it.is_read })
        assertTrue(getDbItems(FeedFilter.Category(categoryB)).none { it.is_read })
    }

    @Test
    fun `deleteOldFeedItems uses the passed filter instead of the selected one`() = runTest(testDispatcher) {
        val (categoryA, categoryB) = insertTwoCategorySources()

        val viewModel = getViewModel()
        advanceUntilIdle()
        viewModel.onFeedFilterSelected(FeedFilter.Category(categoryB))
        advanceUntilIdle()

        viewModel.deleteOldFeedItems(FeedFilter.Category(categoryA))
        advanceUntilIdle()

        assertEquals(listOf("a-new"), getDbItems(FeedFilter.Category(categoryA)).map { it.url_hash })
        assertEquals(
            setOf("b-old", "b-new"),
            getDbItems(FeedFilter.Category(categoryB)).map { it.url_hash }.toSet(),
        )
    }

    @Test
    fun `deleteOldFeedItemsFromAllFeeds ignores the selected filter`() = runTest(testDispatcher) {
        val (categoryA, categoryB) = insertTwoCategorySources()
        databaseHelper.insertFeedSourcePreference(
            feedSourceId = "source-b",
            articleOpenMode = ArticleOpenMode.DEFAULT,
            isHidden = true,
            isPinned = false,
            isNotificationEnabled = false,
            isHideImagesEnabled = false,
        )

        val viewModel = getViewModel()
        advanceUntilIdle()
        viewModel.onFeedFilterSelected(FeedFilter.Category(categoryA))
        advanceUntilIdle()

        viewModel.feedOperationState.test {
            awaitItem()
            viewModel.deleteOldFeedItemsFromAllFeeds()
            assertEquals(FeedOperation.Deleting, awaitItem())
            assertEquals(FeedOperation.None, awaitItem())
        }

        assertEquals(listOf("a-new"), getDbItems(FeedFilter.Category(categoryA)).map { it.url_hash })
        assertEquals(listOf("b-new"), getDbItems(FeedFilter.Category(categoryB)).map { it.url_hash })
    }

    private suspend fun insertTwoCategorySources(): Pair<FeedSourceCategory, FeedSourceCategory> {
        val categoryA = FeedSourceCategory(id = "category-a", title = "A")
        val categoryB = FeedSourceCategory(id = "category-b", title = "B")
        val sourceA = createFeedSource(id = "source-a", title = "Source A", category = categoryA)
        val sourceB = createFeedSource(id = "source-b", title = "Source B", category = categoryB)
        insertFeedSources(sourceA, sourceB)
        val now = Clock.System.now().toEpochMilliseconds()
        val old = now - 8.days.inWholeMilliseconds
        databaseHelper.insertFeedItems(
            listOf(
                buildFeedItem("a-old", "A old", old, sourceA),
                buildFeedItem("a-new", "A new", now, sourceA),
                buildFeedItem("b-old", "B old", old, sourceB),
                buildFeedItem("b-new", "B new", now, sourceB),
            ),
            lastSyncTimestamp = 0,
        )
        return categoryA to categoryB
    }

    @Test
    fun `refreshFeeds triggers fetch`() = runTest(testDispatcher) {
        val category = FeedSourceCategory(id = "category-1", title = "Technology")
        val selectedSource = createFeedSource(id = "source-1", title = "Source 1", category = category)
        val otherSource = createFeedSource(id = "source-2", title = "Source 2", category = category)
        insertFeedSources(selectedSource, otherSource)
        fakeRssParser.setChannel(selectedSource.url, createChannel(title = "Feed 1", link = "https://example.com/1"))
        fakeRssParser.setChannel(otherSource.url, createChannel(title = "Feed 2", link = "https://example.com/2"))

        val viewModel = getViewModel()
        viewModel.onFeedFilterSelected(FeedFilter.Source(selectedSource))
        advanceUntilIdle()

        viewModel.refreshFeeds()
        advanceUntilIdle()

        assertEquals(1, fakeRssParser.callCount)
        assertEquals(listOf(selectedSource.url), fakeRssParser.requestedUrls)
        assertEquals(1, viewModel.refreshTriggerState.value)
    }

    @Test
    fun `getNewFeeds keeps a full refresh with a source filter active`() = runTest(testDispatcher) {
        val category = FeedSourceCategory(id = "category-1", title = "Technology")
        val selectedSource = createFeedSource(id = "source-1", title = "Source 1", category = category)
        val otherSource = createFeedSource(id = "source-2", title = "Source 2", category = category)
        insertFeedSources(selectedSource, otherSource)
        fakeRssParser.setChannel(selectedSource.url, createChannel(title = "Feed 1", link = "https://example.com/1"))
        fakeRssParser.setChannel(otherSource.url, createChannel(title = "Feed 2", link = "https://example.com/2"))

        val viewModel = getViewModel()
        viewModel.onFeedFilterSelected(FeedFilter.Source(selectedSource))
        advanceUntilIdle()

        viewModel.getNewFeeds()
        advanceUntilIdle()

        assertEquals(setOf(selectedSource.url, otherSource.url), fakeRssParser.requestedUrls.toSet())
    }

    @Test
    fun `deleteAllFeeds clears data`() = runTest(testDispatcher) {
        val feedSource = createFeedSource(id = "source-1", title = "Source 1")
        insertFeedSources(feedSource)
        val item = buildFeedItem(id = "item-1", title = "Item 1", pubDateMillis = 1000, source = feedSource)
        databaseHelper.insertFeedItems(listOf(item), lastSyncTimestamp = 0)

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.deleteAllFeeds()
        advanceUntilIdle()

        assertTrue(databaseHelper.getFeedSources().isEmpty())
        assertTrue(getDbItems().isEmpty())
    }

    @Test
    fun `updateFeedSourceFilter updates current filter`() = runTest(testDispatcher) {
        val feedSource = createFeedSource(id = "source-1", title = "Source 1")
        insertFeedSources(feedSource)

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.updateFeedSourceFilter(feedSource.id)
        advanceUntilIdle()

        val filter = viewModel.currentFeedFilter.value
        assertIs<FeedFilter.Source>(filter)
        assertEquals(feedSource.id, filter.feedSource.id)
    }

    @Test
    fun `updateCategoryFilter updates current filter`() = runTest(testDispatcher) {
        val category = FeedSourceCategory(id = "category-1", title = "Tech")
        databaseHelper.insertCategories(listOf(category))

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.updateCategoryFilter(category.id)
        advanceUntilIdle()

        val filter = viewModel.currentFeedFilter.value
        assertIs<FeedFilter.Category>(filter)
        assertEquals(category.id, filter.feedCategory.id)
    }

    @Test
    fun `onFeedFilterSelected updates current filter`() = runTest(testDispatcher) {
        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.onFeedFilterSelected(FeedFilter.Read)
        advanceUntilIdle()

        assertEquals(FeedFilter.Read, viewModel.currentFeedFilter.value)
    }

    @Test
    fun `updateReadStatus updates database`() = runTest(testDispatcher) {
        val feedSource = createFeedSource(id = "source-1", title = "Source 1")
        insertFeedSources(feedSource)
        val item = buildFeedItem(id = "item-1", title = "Item 1", pubDateMillis = 1000, source = feedSource)
        databaseHelper.insertFeedItems(listOf(item), lastSyncTimestamp = 0)

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.updateReadStatus(FeedItemId(item.id), read = true)
        advanceUntilIdle()

        val dbItem = getDbItems().first()
        assertTrue(dbItem.is_read)
    }

    @Test
    fun `updateBookmarkStatus updates database`() = runTest(testDispatcher) {
        val feedSource = createFeedSource(id = "source-1", title = "Source 1")
        insertFeedSources(feedSource)
        val item = buildFeedItem(id = "item-1", title = "Item 1", pubDateMillis = 1000, source = feedSource)
        databaseHelper.insertFeedItems(listOf(item), lastSyncTimestamp = 0)

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.updateBookmarkStatus(FeedItemId(item.id), bookmarked = true)
        advanceUntilIdle()

        val dbItem = getDbItems().first()
        assertTrue(dbItem.is_bookmarked)
    }

    @Test
    fun `toggleFeedPin updates preference`() = runTest(testDispatcher) {
        val feedSource = createFeedSource(id = "source-1", title = "Source 1", isPinned = false)
        insertFeedSources(feedSource)

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.toggleFeedPin(feedSource)
        advanceUntilIdle()

        val updatedFeedSource = databaseHelper.getFeedSource(feedSource.id)
        assertNotNull(updatedFeedSource)
        assertTrue(updatedFeedSource.isPinned)
    }

    @Test
    fun `drawer pinned feed sources are sorted by pinned position`() = runTest(testDispatcher) {
        val alphaSource = createFeedSource(id = "source-alpha", title = "Alpha")
        val betaSource = createFeedSource(id = "source-beta", title = "Beta")
        insertFeedSources(alphaSource, betaSource)
        insertPinnedPreference(alphaSource)
        insertPinnedPreference(betaSource)
        databaseHelper.updatePinnedPositions(listOf(betaSource.id, alphaSource.id))

        val viewModel = getViewModel()
        advanceUntilIdle()

        val pinnedTitles = viewModel.navDrawerState.value.pinnedFeedSources
            .filterIsInstance<DrawerItem.DrawerFeedSource>()
            .map { it.feedSource.title }
        assertEquals(listOf("Beta", "Alpha"), pinnedTitles)
    }

    @Test
    fun `reorderPinnedFeedSources persists pinned positions`() = runTest(testDispatcher) {
        val alphaSource = createFeedSource(id = "source-alpha", title = "Alpha")
        val betaSource = createFeedSource(id = "source-beta", title = "Beta")
        insertFeedSources(alphaSource, betaSource)
        insertPinnedPreference(alphaSource)
        insertPinnedPreference(betaSource)

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.reorderPinnedFeedSources(listOf(betaSource, alphaSource))
        advanceUntilIdle()

        assertEquals(0, databaseHelper.getFeedSource(betaSource.id)?.pinnedPosition)
        assertEquals(1, databaseHelper.getFeedSource(alphaSource.id)?.pinnedPosition)
    }

    @Test
    fun `reorderPinnedFeedSources updates drawer state immediately`() = runTest(testDispatcher) {
        val alphaSource = createFeedSource(id = "source-alpha", title = "Alpha")
        val betaSource = createFeedSource(id = "source-beta", title = "Beta")
        insertFeedSources(alphaSource, betaSource)
        insertPinnedPreference(alphaSource)
        insertPinnedPreference(betaSource)

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.reorderPinnedFeedSources(listOf(betaSource, alphaSource))

        val pinnedTitles = viewModel.navDrawerState.value.pinnedFeedSources
            .filterIsInstance<DrawerItem.DrawerFeedSource>()
            .map { it.feedSource.title }
        assertEquals(listOf("Beta", "Alpha"), pinnedTitles)
    }

    @Test
    fun `toggleFeedPin appends newly pinned feed source`() = runTest(testDispatcher) {
        val alphaSource = createFeedSource(id = "source-alpha", title = "Alpha")
        val betaSource = createFeedSource(id = "source-beta", title = "Beta")
        val gammaSource = createFeedSource(id = "source-gamma", title = "Gamma")
        insertFeedSources(alphaSource, betaSource, gammaSource)
        insertPinnedPreference(alphaSource)
        insertPinnedPreference(betaSource)
        databaseHelper.updatePinnedPositions(listOf(betaSource.id, alphaSource.id))

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.toggleFeedPin(gammaSource)
        advanceUntilIdle()

        val pinnedTitles = viewModel.navDrawerState.value.pinnedFeedSources
            .filterIsInstance<DrawerItem.DrawerFeedSource>()
            .map { it.feedSource.title }
        assertEquals(listOf("Beta", "Alpha", "Gamma"), pinnedTitles)
        assertEquals(2, databaseHelper.getFeedSource(gammaSource.id)?.pinnedPosition)
    }

    @Test
    fun `drawer category feed sources are sorted by position`() = runTest(testDispatcher) {
        val techCategory = FeedSourceCategory(id = "category-tech", title = "Tech")
        val alphaSource = createFeedSource(id = "source-alpha", title = "Alpha", category = techCategory)
        val betaSource = createFeedSource(id = "source-beta", title = "Beta", category = techCategory)
        insertFeedSources(alphaSource, betaSource)
        databaseHelper.updateFeedSourcePositions(listOf(betaSource.id, alphaSource.id))

        val viewModel = getViewModel()
        advanceUntilIdle()

        val categoryFeedTitles = viewModel.navDrawerState.value.feedSourcesByCategory.values
            .first()
            .filterIsInstance<DrawerItem.DrawerFeedSource>()
            .map { it.feedSource.title }
        assertEquals(listOf("Beta", "Alpha"), categoryFeedTitles)
    }

    @Test
    fun `drawer exposes mixed uncategorized feed sources as no category section`() = runTest(testDispatcher) {
        val techCategory = FeedSourceCategory(id = "category-tech", title = "Tech")
        val uncategorizedSource = createFeedSource(id = "source-uncategorized", title = "Uncategorized")
        val techSource = createFeedSource(id = "source-tech", title = "Tech", category = techCategory)
        insertFeedSources(uncategorizedSource, techSource)

        val viewModel = getViewModel()
        advanceUntilIdle()

        val grouped = viewModel.navDrawerState.value.feedSourcesByCategory.mapKeys { entry ->
            entry.key.feedSourceCategory?.id
        }
        assertEquals(emptyList(), viewModel.navDrawerState.value.feedSourcesWithoutCategory)
        assertEquals(
            listOf(uncategorizedSource.id),
            grouped[null]?.filterIsInstance<DrawerItem.DrawerFeedSource>()?.map { it.feedSource.id },
        )
        assertEquals(
            listOf(techSource.id),
            grouped[techCategory.id]?.filterIsInstance<DrawerItem.DrawerFeedSource>()?.map { it.feedSource.id },
        )
    }

    @Test
    fun `reorderFeedSources persists feed source positions`() = runTest(testDispatcher) {
        val techCategory = FeedSourceCategory(id = "category-tech", title = "Tech")
        val alphaSource = createFeedSource(id = "source-alpha", title = "Alpha", category = techCategory)
        val betaSource = createFeedSource(id = "source-beta", title = "Beta", category = techCategory)
        insertFeedSources(alphaSource, betaSource)

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.reorderFeedSources(listOf(betaSource, alphaSource))
        advanceUntilIdle()

        assertEquals(0, databaseHelper.getFeedSource(betaSource.id)?.position)
        assertEquals(1, databaseHelper.getFeedSource(alphaSource.id)?.position)
    }

    @Test
    fun `reorderFeedSources updates drawer state immediately`() = runTest(testDispatcher) {
        val techCategory = FeedSourceCategory(id = "category-tech", title = "Tech")
        val alphaSource = createFeedSource(id = "source-alpha", title = "Alpha", category = techCategory)
        val betaSource = createFeedSource(id = "source-beta", title = "Beta", category = techCategory)
        insertFeedSources(alphaSource, betaSource)

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.reorderFeedSources(listOf(betaSource, alphaSource))

        val feedSourceTitles = viewModel.navDrawerState.value.feedSourcesByCategory.values
            .first()
            .filterIsInstance<DrawerItem.DrawerFeedSource>()
            .map { it.feedSource.title }
        assertEquals(listOf("Beta", "Alpha"), feedSourceTitles)
    }

    @Test
    fun `reorderFeedSources persists mixed uncategorized feed source positions`() = runTest(testDispatcher) {
        val techCategory = FeedSourceCategory(id = "category-tech", title = "Tech")
        val alphaSource = createFeedSource(id = "source-alpha", title = "Alpha")
        val betaSource = createFeedSource(id = "source-beta", title = "Beta")
        val techSource = createFeedSource(id = "source-tech", title = "Tech", category = techCategory)
        insertFeedSources(alphaSource, betaSource, techSource)

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.reorderFeedSources(listOf(betaSource, alphaSource))
        advanceUntilIdle()

        assertEquals(0, databaseHelper.getFeedSource(betaSource.id)?.position)
        assertEquals(1, databaseHelper.getFeedSource(alphaSource.id)?.position)
        assertEquals(0, databaseHelper.getFeedSource(techSource.id)?.position)
    }

    @Test
    fun `reorderCategories persists category positions`() = runTest(testDispatcher) {
        val alphaCategory = FeedSourceCategory(id = "category-alpha", title = "Alpha")
        val betaCategory = FeedSourceCategory(id = "category-beta", title = "Beta")
        databaseHelper.insertCategories(listOf(alphaCategory, betaCategory))

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.reorderCategories(
            listOf(
                DrawerItem.DrawerFeedSource.FeedSourceCategoryWrapper(betaCategory),
                DrawerItem.DrawerFeedSource.FeedSourceCategoryWrapper(alphaCategory),
            ),
        )
        advanceUntilIdle()

        val savedCategories = databaseHelper.getFeedSourceCategories()
        assertEquals(listOf("Beta", "Alpha"), savedCategories.map { it.title })
        assertEquals(listOf(0, 1), savedCategories.map { it.position })
    }

    @Test
    fun `reorderCategories updates drawer state immediately`() = runTest(testDispatcher) {
        val alphaCategory = FeedSourceCategory(id = "category-alpha", title = "Alpha")
        val betaCategory = FeedSourceCategory(id = "category-beta", title = "Beta")
        val alphaSource = createFeedSource(id = "source-alpha", title = "Alpha", category = alphaCategory)
        val betaSource = createFeedSource(id = "source-beta", title = "Beta", category = betaCategory)
        insertFeedSources(alphaSource, betaSource)

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.reorderCategories(
            listOf(
                DrawerItem.DrawerFeedSource.FeedSourceCategoryWrapper(betaCategory),
                DrawerItem.DrawerFeedSource.FeedSourceCategoryWrapper(alphaCategory),
            ),
        )

        val categoryTitles = viewModel.navDrawerState.value.feedSourcesByCategory.keys
            .map { it.feedSourceCategory?.title }
        assertEquals(listOf("Beta", "Alpha"), categoryTitles)
    }

    @Test
    fun `reorderCategories persists uncategorized group position`() = runTest(testDispatcher) {
        val techCategory = FeedSourceCategory(id = "category-tech", title = "Tech")
        val newsCategory = FeedSourceCategory(id = "category-news", title = "News")
        val uncategorizedSource = createFeedSource(id = "source-uncategorized", title = "Uncategorized")
        val techSource = createFeedSource(id = "source-tech", title = "Tech", category = techCategory)
        val newsSource = createFeedSource(id = "source-news", title = "News", category = newsCategory)
        insertFeedSources(uncategorizedSource, techSource, newsSource)

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.reorderCategories(
            listOf(
                DrawerItem.DrawerFeedSource.FeedSourceCategoryWrapper(techCategory),
                DrawerItem.DrawerFeedSource.FeedSourceCategoryWrapper(null),
                DrawerItem.DrawerFeedSource.FeedSourceCategoryWrapper(newsCategory),
            ),
        )
        advanceUntilIdle()

        assertEquals(1, viewModel.navDrawerState.value.uncategorizedPosition)
        val orderedGroupIds = viewModel.navDrawerState.value.feedSourcesByCategory.keys
            .map { it.feedSourceCategory?.id }
        assertEquals(listOf(techCategory.id, null, newsCategory.id), orderedGroupIds)

        val savedCategories = databaseHelper.getFeedSourceCategories()
        assertEquals(listOf("Tech", "News"), savedCategories.map { it.title })
        assertEquals(listOf(0, 2), savedCategories.map { it.position })
    }

    @Test
    fun `deleteFeedSource removes feed source`() = runTest(testDispatcher) {
        val feedSource = createFeedSource(id = "source-1", title = "Source 1")
        insertFeedSources(feedSource)

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.deleteFeedSource(feedSource)
        advanceUntilIdle()

        val updatedFeedSource = databaseHelper.getFeedSource(feedSource.id)
        assertEquals(null, updatedFeedSource)
    }

    @Test
    fun `deleteFeedSource emits loading state`() = runTest(testDispatcher) {
        val feedSource = createFeedSource(id = "source-1", title = "Source 1")
        insertFeedSources(feedSource)

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.feedOperationState.test {
            awaitItem()
            viewModel.deleteFeedSource(feedSource)
            assertEquals(FeedOperation.Deleting, awaitItem())
            assertEquals(FeedOperation.None, awaitItem())
        }
    }

    @Test
    fun `deleteAllFeedsInCategory emits loading state`() = runTest(testDispatcher) {
        val feedSource1 = createFeedSource(id = "source-1", title = "Source 1")
        val feedSource2 = createFeedSource(id = "source-2", title = "Source 2")
        insertFeedSources(feedSource1, feedSource2)

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.feedOperationState.test {
            awaitItem()
            viewModel.deleteAllFeedsInCategory(listOf(feedSource1, feedSource2))
            assertEquals(FeedOperation.Deleting, awaitItem())
            assertEquals(FeedOperation.None, awaitItem())
        }
    }

    @Test
    fun `deleteCategory emits loading state`() = runTest(testDispatcher) {
        val category = FeedSourceCategory(id = "category-1", title = "Tech")
        databaseHelper.insertCategories(listOf(category))

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.feedOperationState.test {
            awaitItem()
            viewModel.deleteCategory(CategoryId(category.id))
            assertEquals(FeedOperation.Deleting, awaitItem())
            assertEquals(FeedOperation.None, awaitItem())
        }
    }

    @Test
    fun `updateCategoryName updates category`() = runTest(testDispatcher) {
        val category = FeedSourceCategory(id = "category-1", title = "Old")
        databaseHelper.insertCategories(listOf(category))

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.updateCategoryName(CategoryId(category.id), CategoryName("New"))
        advanceUntilIdle()

        val updatedCategory = databaseHelper.getFeedSourceCategory(category.id)
        assertNotNull(updatedCategory)
        assertEquals("New", updatedCategory.title)
    }

    @Test
    fun `deleteCategory removes category and resets feed sources`() = runTest(testDispatcher) {
        val category = FeedSourceCategory(id = "category-1", title = "Tech")
        databaseHelper.insertCategories(listOf(category))
        val feedSource = createFeedSource(id = "source-1", title = "Source 1", category = category)
        insertFeedSources(feedSource)

        val viewModel = getViewModel()
        advanceUntilIdle()

        viewModel.deleteCategory(CategoryId(category.id))
        advanceUntilIdle()

        val updatedCategory = databaseHelper.getFeedSourceCategory(category.id)
        assertEquals(null, updatedCategory)
        val updatedFeedSource = databaseHelper.getFeedSource(feedSource.id)
        assertNotNull(updatedFeedSource)
        assertEquals(null, updatedFeedSource.category)
    }

    @Test
    fun `errorState maps errors to ui errors`() = runTest(testDispatcher) {
        val viewModel = getViewModel()

        viewModel.errorState.test {
            feedStateRepository.emitErrorState(DatabaseError(DatabaseErrorCode.FeedRetrievalFailed))
            assertEquals(UIErrorState.DatabaseError(DatabaseErrorCode.FeedRetrievalFailed), awaitItem())

            feedStateRepository.emitErrorState(SyncError(com.prof18.feedflow.core.model.FeedSyncError.SyncFeedsFailed))
            assertEquals(
                UIErrorState.SyncError(com.prof18.feedflow.core.model.FeedSyncError.SyncFeedsFailed),
                awaitItem(),
            )

            feedStateRepository.emitErrorState(DeleteFeedSourceError())
            assertEquals(UIErrorState.DeleteFeedSourceError, awaitItem())
        }
    }

    @Test
    fun `getCurrentThemeMode reads settings`() = runTest(testDispatcher) {
        settingsRepository.setThemeMode(ThemeMode.DARK)
        val viewModel = getViewModel()
        advanceUntilIdle()

        assertEquals(ThemeMode.DARK, viewModel.getCurrentThemeMode())
    }

    @Test
    fun `viewMenuState initial value matches repository defaults`() = runTest(testDispatcher) {
        val viewModel = getViewModel()
        advanceUntilIdle()

        val state = viewModel.viewMenuState.value
        assertEquals(FeedOrder.NEWEST_FIRST, state.feedOrder)
        assertEquals(false, state.showReadArticlesTimeline)
    }

    private fun getViewModel(): HomeViewModel = get()

    private suspend fun insertFeedSources(vararg sources: FeedSource) {
        val categories = sources.mapNotNull { it.category }.distinctBy { it.id }
        if (categories.isNotEmpty()) {
            databaseHelper.insertCategories(categories)
        }
        databaseHelper.insertFeedSource(sources.map { it.toParsedFeedSource() })
    }

    private suspend fun insertPinnedPreference(feedSource: FeedSource) {
        databaseHelper.insertFeedSourcePreference(
            feedSourceId = feedSource.id,
            articleOpenMode = ArticleOpenMode.DEFAULT,
            isHidden = false,
            isPinned = true,
            isNotificationEnabled = false,
            isHideImagesEnabled = false,
        )
    }

    private fun createFeedSource(
        id: String,
        title: String,
        category: FeedSourceCategory? = null,
        isPinned: Boolean = false,
    ): FeedSource = FeedSourceGenerator.feedSource(
        id = id,
        url = "https://example.com/$id/rss.xml",
        title = title,
        category = category,
        lastSyncTimestamp = null,
        logoUrl = null,
        websiteUrl = null,
        fetchFailed = false,
        isPinned = isPinned,
    )

    private fun createChannel(
        title: String,
        link: String,
        items: List<RssItem> = emptyList(),
    ) = RssChannelGenerator.rssChannel(
        title = title,
        link = link,
        items = items,
    )

    private fun createItem(
        id: String,
        title: String,
        link: String,
    ) = RssItemGenerator.rssItem(
        guid = id,
        title = title,
        link = link,
        categories = emptyList(),
        commentsUrl = null,
    )

    private suspend fun getDbItems(feedFilter: FeedFilter = FeedFilter.Timeline) = databaseHelper.getFeedItems(
        feedFilter = feedFilter,
        pageSize = 100,
        showReadItems = true,
        sortOrder = com.prof18.feedflow.core.model.FeedOrder.NEWEST_FIRST,
    )

    private class FakeRssParserWrapper : RssParserWrapper {
        private val channelByUrl = mutableMapOf<String, RssChannel>()
        val requestedUrls = mutableListOf<String>()
        var callCount: Int = 0
            private set

        fun setChannel(url: String, channel: RssChannel) {
            channelByUrl[url] = channel
        }

        override suspend fun getRssChannel(url: String, allowBrowserTier: Boolean): RssChannel {
            callCount += 1
            requestedUrls.add(url)
            return requireNotNull(channelByUrl[url]) { "Missing channel for $url" }
        }
    }

    private class FakeFeedSourceLogoRetriever : FeedSourceLogoRetriever {
        override suspend fun getFeedSourceLogoUrl(rssChannel: RssChannel, feedUrl: String): String? = null
        override suspend fun getFeedSourceLogoUrl(websiteLink: String?): String? = null
        override suspend fun isStoredLogoStillAvailable(logoUrl: String): Boolean = true
        override suspend fun invalidateLookupCaches() = Unit
    }

    private class FakeHtmlParser : HtmlParser {
        override fun getTextFromHTML(html: String): String? = html
        override fun getFaviconUrl(html: String): String? = null
        override fun getRssUrl(html: String): String? = null
        override fun parseFeedContent(html: String, baseUrl: String?): ParsedFeedContent =
            ParsedFeedContent(text = html, commentsUrl = null)
    }
}

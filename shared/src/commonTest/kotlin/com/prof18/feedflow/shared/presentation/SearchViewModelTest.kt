package com.prof18.feedflow.shared.presentation

import androidx.lifecycle.ViewModelStore
import app.cash.turbine.test
import com.prof18.feedflow.core.model.ArticleOpenMode
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedItem
import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.model.FeedOrder
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.FeedSourceCategory
import com.prof18.feedflow.core.model.FeedSyncError
import com.prof18.feedflow.core.model.ParsedFeedSource
import com.prof18.feedflow.core.model.SearchFilter
import com.prof18.feedflow.core.model.SearchState
import com.prof18.feedflow.core.model.SwipeActionType
import com.prof18.feedflow.core.model.SwipeDirection
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.shared.data.FeedAppearanceSettingsRepository
import com.prof18.feedflow.shared.domain.feed.ArticleNavigationRepository
import com.prof18.feedflow.shared.domain.feed.ArticlePosition
import com.prof18.feedflow.shared.domain.feed.FeedStateRepository
import com.prof18.feedflow.shared.presentation.model.DatabaseError
import com.prof18.feedflow.shared.presentation.model.DeleteFeedSourceError
import com.prof18.feedflow.shared.presentation.model.SyncError
import com.prof18.feedflow.shared.presentation.model.UIErrorState
import com.prof18.feedflow.shared.test.KoinTestBase
import com.prof18.feedflow.shared.test.TestDispatcherProvider.testDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.koin.test.get
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.milliseconds
import com.prof18.feedflow.core.model.DatabaseError as DatabaseErrorCode

class SearchViewModelTest : KoinTestBase() {

    @Test
    fun `initial state uses timeline defaults`() = runTest(testDispatcher) {
        val viewModel = getViewModel()

        assertEquals(SearchState.EmptyState, viewModel.searchState.value)
        assertEquals("", viewModel.searchQueryState.value)
        assertEquals(SearchFilter.All, viewModel.searchFilterState.value)
        assertEquals(null, viewModel.searchFeedFilterState.value)
    }

    @Test
    fun `initial search filter uses bookmarks when current feed filter is bookmarks`() = runTest(testDispatcher) {
        val feedStateRepository = getFeedStateRepository()

        feedStateRepository.updateFeedFilter(FeedFilter.Bookmarks)
        val viewModel = getViewModel()

        assertEquals(SearchFilter.Bookmarks, viewModel.searchFilterState.value)
        assertEquals(null, viewModel.searchFeedFilterState.value)
    }

    @Test
    fun `initial search filter uses read when current feed filter is read`() = runTest(testDispatcher) {
        val feedStateRepository = getFeedStateRepository()

        feedStateRepository.updateFeedFilter(FeedFilter.Read)
        val viewModel = getViewModel()

        assertEquals(SearchFilter.Read, viewModel.searchFilterState.value)
        assertEquals(null, viewModel.searchFeedFilterState.value)
    }

    @Test
    fun `initial search filter uses current feed for source filter and narrows search`() = runTest(testDispatcher) {
        val feedStateRepository = getFeedStateRepository()
        val databaseHelper = getDatabaseHelper()

        val sourceA = createFeedSource(id = "source-a", title = "Source A")
        val sourceB = createFeedSource(id = "source-b", title = "Source B")
        insertFeedSources(databaseHelper, sourceA, sourceB)

        val itemA = createFeedItem(
            id = "item-a",
            title = "Query Match",
            feedSource = sourceA,
            pubDateMillis = 2000,
        )
        val itemB = createFeedItem(
            id = "item-b",
            title = "Query Match",
            feedSource = sourceB,
            pubDateMillis = 1000,
        )
        databaseHelper.insertFeedItems(listOf(itemA, itemB), lastSyncTimestamp = 0)

        feedStateRepository.updateFeedSourceFilter(sourceA.id)
        val viewModel = getViewModel()

        assertEquals(SearchFilter.CurrentFeed, viewModel.searchFilterState.value)
        val searchFeedFilter = viewModel.searchFeedFilterState.value
        assertIs<FeedFilter.Source>(searchFeedFilter)
        assertEquals(sourceA.id, searchFeedFilter.feedSource.id)

        viewModel.updateSearchQuery("Query")

        advanceTimeBy(500.milliseconds)
        advanceUntilIdle()

        val state = viewModel.searchState.value as SearchState.DataFound
        assertEquals(listOf(itemA.id), state.items.map { it.id })
    }

    @Test
    fun `search context follows source changes after returning to home`() = runTest(testDispatcher) {
        val feedStateRepository = getFeedStateRepository()
        val databaseHelper = getDatabaseHelper()

        val sourceA = createFeedSource(id = "source-return-a", title = "Source Return A")
        val sourceB = createFeedSource(id = "source-return-b", title = "Source Return B")
        insertFeedSources(databaseHelper, sourceA, sourceB)

        val itemA = createFeedItem(
            id = "item-return-a",
            title = "Return Match",
            feedSource = sourceA,
            pubDateMillis = 2000,
        )
        val itemB = createFeedItem(
            id = "item-return-b",
            title = "Return Match",
            feedSource = sourceB,
            pubDateMillis = 1000,
        )
        databaseHelper.insertFeedItems(listOf(itemA, itemB), lastSyncTimestamp = 0)

        feedStateRepository.updateFeedSourceFilter(sourceA.id)
        val viewModel = getViewModel()

        viewModel.resetSearch()
        feedStateRepository.updateFeedSourceFilter(sourceB.id)
        advanceUntilIdle()

        val searchFeedFilter = viewModel.searchFeedFilterState.value
        assertIs<FeedFilter.Source>(searchFeedFilter)
        assertEquals(sourceB.id, searchFeedFilter.feedSource.id)

        viewModel.updateSearchQuery("Return")

        advanceTimeBy(500.milliseconds)
        advanceUntilIdle()

        val state = viewModel.searchState.value as SearchState.DataFound
        assertEquals(listOf(itemB.id), state.items.map { it.id })
    }

    @Test
    fun `updateSearchFilter does not search when query is blank`() = runTest(testDispatcher) {
        val viewModel = getViewModel()

        viewModel.updateSearchFilter(SearchFilter.Read)

        assertEquals(SearchState.EmptyState, viewModel.searchState.value)
        assertEquals(SearchFilter.Read, viewModel.searchFilterState.value)
    }

    @Test
    fun `search returns no data when query does not match`() = runTest(testDispatcher) {
        val viewModel = getViewModel()

        viewModel.updateSearchQuery("missing")

        advanceTimeBy(500.milliseconds)
        advanceUntilIdle()

        assertEquals(SearchState.NoDataFound(searchQuery = "missing"), viewModel.searchState.value)
    }

    @Test
    fun `search treats hyphen as separator for FTS queries`() = runTest(testDispatcher) {
        val viewModel = getViewModel()
        val databaseHelper = getDatabaseHelper()

        val feedSource = createFeedSource(id = "source-hyphen", title = "Source Hyphen")
        insertFeedSources(databaseHelper, feedSource)

        val hyphenatedItem = createFeedItem(
            id = "item-hyphenated",
            title = "Mini-Solaranlage guide",
            feedSource = feedSource,
            pubDateMillis = 2000,
        )
        val controlItem = createFeedItem(
            id = "item-control",
            title = "Miniature lights",
            feedSource = feedSource,
            pubDateMillis = 1000,
        )
        databaseHelper.insertFeedItems(listOf(hyphenatedItem, controlItem), lastSyncTimestamp = 0)

        viewModel.updateSearchQuery("Mini-Solar")

        advanceTimeBy(500.milliseconds)
        advanceUntilIdle()

        val state = viewModel.searchState.value as SearchState.DataFound
        assertEquals(listOf(hyphenatedItem.id), state.items.map { it.id })
    }

    @Test
    fun `search preserves plus symbols for FTS queries`() = runTest(testDispatcher) {
        val viewModel = getViewModel()
        val databaseHelper = getDatabaseHelper()

        val feedSource = createFeedSource(id = "source-symbols", title = "Source Symbols")
        insertFeedSources(databaseHelper, feedSource)

        val cppItem = createFeedItem(
            id = "item-cpp",
            title = "C++ Memory model explained",
            feedSource = feedSource,
            pubDateMillis = 2000,
        )
        val controlItem = createFeedItem(
            id = "item-control-symbols",
            title = "Cats weekly roundup",
            feedSource = feedSource,
            pubDateMillis = 1000,
        )
        databaseHelper.insertFeedItems(listOf(cppItem, controlItem), lastSyncTimestamp = 0)

        viewModel.updateSearchQuery("C++")

        advanceTimeBy(500.milliseconds)
        advanceUntilIdle()

        val state = viewModel.searchState.value as SearchState.DataFound
        assertEquals(listOf(cppItem.id), state.items.map { it.id })
    }

    @Test
    fun `search preserves hash symbols for FTS queries`() = runTest(testDispatcher) {
        val viewModel = getViewModel()
        val databaseHelper = getDatabaseHelper()

        val feedSource = createFeedSource(id = "source-hash-symbols", title = "Source Hash Symbols")
        insertFeedSources(databaseHelper, feedSource)

        val cSharpItem = createFeedItem(
            id = "item-csharp",
            title = "C# Pattern matching tips",
            feedSource = feedSource,
            pubDateMillis = 2000,
        )
        val controlItem = createFeedItem(
            id = "item-control-hash-symbols",
            title = "Cats weekly roundup",
            feedSource = feedSource,
            pubDateMillis = 1000,
        )
        databaseHelper.insertFeedItems(listOf(cSharpItem, controlItem), lastSyncTimestamp = 0)

        viewModel.updateSearchQuery("C#")

        advanceTimeBy(500.milliseconds)
        advanceUntilIdle()

        val state = viewModel.searchState.value as SearchState.DataFound
        assertEquals(listOf(cSharpItem.id), state.items.map { it.id })
    }

    @Test
    fun `updateSearchFilter re-runs search for read and bookmarked items`() = runTest(testDispatcher) {
        val viewModel = getViewModel()
        val databaseHelper = getDatabaseHelper()

        val feedSource = createFeedSource(id = "source-3", title = "Source 3")
        insertFeedSources(databaseHelper, feedSource)

        val readItem = createFeedItem(
            id = "item-read",
            title = "Filter Match",
            feedSource = feedSource,
            pubDateMillis = 3000,
            isRead = true,
        )
        val bookmarkedItem = createFeedItem(
            id = "item-bookmarked",
            title = "Filter Match",
            feedSource = feedSource,
            pubDateMillis = 2000,
            isBookmarked = true,
        )
        val otherItem = createFeedItem(
            id = "item-other",
            title = "Filter Match",
            feedSource = feedSource,
            pubDateMillis = 1000,
        )
        databaseHelper.insertFeedItems(listOf(readItem, bookmarkedItem, otherItem), lastSyncTimestamp = 0)
        databaseHelper.updateReadStatus(FeedItemId(readItem.id), true)
        databaseHelper.updateBookmarkStatus(FeedItemId(bookmarkedItem.id), true)

        viewModel.updateSearchQuery("Filter")

        advanceTimeBy(500.milliseconds)
        advanceUntilIdle()

        val initialState = viewModel.searchState.value as SearchState.DataFound
        assertEquals(
            listOf(
                readItem.id,
                bookmarkedItem.id,
                otherItem.id,
            ),
            initialState.items.map { it.id },
        )

        viewModel.updateSearchFilter(SearchFilter.Read)

        advanceUntilIdle()

        val readState = viewModel.searchState.value as SearchState.DataFound
        assertEquals(listOf(readItem.id), readState.items.map { it.id })

        viewModel.updateSearchFilter(SearchFilter.Bookmarks)

        advanceUntilIdle()

        val bookmarkState = viewModel.searchState.value as SearchState.DataFound
        assertEquals(listOf(bookmarkedItem.id), bookmarkState.items.map { it.id })
    }

    @Test
    fun `resetSearch clears query and restores current feed filter`() = runTest(testDispatcher) {
        val feedStateRepository = getFeedStateRepository()
        val databaseHelper = getDatabaseHelper()

        val sourceA = createFeedSource(id = "source-reset-a", title = "Source Reset A")
        val sourceB = createFeedSource(id = "source-reset-b", title = "Source Reset B")
        insertFeedSources(databaseHelper, sourceA, sourceB)

        feedStateRepository.updateFeedSourceFilter(sourceA.id)
        val viewModel = getViewModel()

        viewModel.updateSearchQuery("Query")
        viewModel.updateSearchFilter(SearchFilter.Bookmarks)

        feedStateRepository.updateFeedSourceFilter(sourceB.id)
        viewModel.resetSearch()
        advanceUntilIdle()

        assertEquals("", viewModel.searchQueryState.value)
        assertEquals(SearchState.EmptyState, viewModel.searchState.value)
        assertEquals(SearchFilter.CurrentFeed, viewModel.searchFilterState.value)
        val searchFeedFilter = viewModel.searchFeedFilterState.value
        assertIs<FeedFilter.Source>(searchFeedFilter)
        assertEquals(sourceB.id, searchFeedFilter.feedSource.id)
    }

    @Test
    fun `resetSearch cancels active search updates`() = runTest(testDispatcher) {
        val viewModel = getViewModel()
        val databaseHelper = getDatabaseHelper()

        val feedSource = createFeedSource(id = "source-reset-search", title = "Source Reset Search")
        insertFeedSources(databaseHelper, feedSource)

        val initialItem = createFeedItem(
            id = "reset-item-initial",
            title = "Reset Match",
            feedSource = feedSource,
            pubDateMillis = 2000,
        )
        databaseHelper.insertFeedItems(listOf(initialItem), lastSyncTimestamp = 0)

        viewModel.updateSearchQuery("Reset")

        advanceTimeBy(500.milliseconds)
        advanceUntilIdle()

        assertIs<SearchState.DataFound>(viewModel.searchState.value)

        viewModel.resetSearch()
        advanceUntilIdle()

        val updatedItem = createFeedItem(
            id = "reset-item-updated",
            title = "Reset Match Updated",
            feedSource = feedSource,
            pubDateMillis = 3000,
        )
        databaseHelper.insertFeedItems(listOf(updatedItem), lastSyncTimestamp = 0)
        advanceUntilIdle()

        assertEquals("", viewModel.searchQueryState.value)
        assertEquals(SearchState.EmptyState, viewModel.searchState.value)
    }

    @Test
    fun `updateSearchFilter shows only unread items for Unread`() = runTest(testDispatcher) {
        val viewModel = getViewModel()
        val databaseHelper = getDatabaseHelper()

        val feedSource = createFeedSource(id = "source-unread", title = "Source Unread")
        insertFeedSources(databaseHelper, feedSource)

        val readItem = createFeedItem(
            id = "item-unread-filter-read",
            title = "Filter Match",
            feedSource = feedSource,
            pubDateMillis = 2000,
        )
        val unreadItem = createFeedItem(
            id = "item-unread-filter-unread",
            title = "Filter Match",
            feedSource = feedSource,
            pubDateMillis = 1000,
        )
        databaseHelper.insertFeedItems(listOf(readItem, unreadItem), lastSyncTimestamp = 0)
        databaseHelper.updateReadStatus(FeedItemId(readItem.id), true)

        viewModel.updateSearchQuery("Filter")
        advanceTimeBy(500.milliseconds)
        advanceUntilIdle()

        viewModel.updateSearchFilter(SearchFilter.Unread)
        advanceUntilIdle()

        val state = viewModel.searchState.value as SearchState.DataFound
        assertEquals(listOf(unreadItem.id), state.items.map { it.id })
    }

    @Test
    fun `Unread search keeps a result after it is marked read`() = runTest(testDispatcher) {
        val viewModel = getViewModel()
        val databaseHelper = getDatabaseHelper()

        val feedSource = createFeedSource(id = "source-unread-keep", title = "Source Unread Keep")
        insertFeedSources(databaseHelper, feedSource)

        val firstItem = createFeedItem(
            id = "item-unread-keep-first",
            title = "Keep Match",
            feedSource = feedSource,
            pubDateMillis = 2000,
        )
        val secondItem = createFeedItem(
            id = "item-unread-keep-second",
            title = "Keep Match",
            feedSource = feedSource,
            pubDateMillis = 1000,
        )
        databaseHelper.insertFeedItems(listOf(firstItem, secondItem), lastSyncTimestamp = 0)

        viewModel.updateSearchFilter(SearchFilter.Unread)
        viewModel.updateSearchQuery("Keep")
        advanceTimeBy(500.milliseconds)
        advanceUntilIdle()

        viewModel.onReadStatusClick(FeedItemId(firstItem.id), read = true)
        advanceUntilIdle()

        val state = viewModel.searchState.value as SearchState.DataFound
        assertEquals(listOf(firstItem.id, secondItem.id), state.items.map { it.id })
        assertEquals(true, state.items.first { it.id == firstItem.id }.isRead)
        assertEquals(true, viewModel.isCurrentSearchResult(firstItem.id))
    }

    @Test
    fun `swipeActions follows the appearance settings`() = runTest(testDispatcher) {
        val viewModel = getViewModel()
        val appearanceSettings: FeedAppearanceSettingsRepository = get()

        appearanceSettings.setSwipeAction(SwipeDirection.LEFT, SwipeActionType.TOGGLE_BOOKMARK_STATUS)

        assertEquals(SwipeActionType.TOGGLE_BOOKMARK_STATUS, viewModel.swipeActions.value.leftSwipeAction)
    }

    @Test
    fun `bookmark and read actions update the database`() = runTest(testDispatcher) {
        val viewModel = getViewModel()
        val databaseHelper = getDatabaseHelper()

        val feedSource = createFeedSource(id = "source-4", title = "Source 4")
        insertFeedSources(databaseHelper, feedSource)

        val item = createFeedItem(
            id = "item-actions",
            title = "Actions Item",
            feedSource = feedSource,
            pubDateMillis = 1000,
        )
        databaseHelper.insertFeedItems(listOf(item), lastSyncTimestamp = 0)

        viewModel.onBookmarkClick(FeedItemId(item.id), bookmarked = true)
        viewModel.onReadStatusClick(FeedItemId(item.id), read = true)
        advanceUntilIdle()

        val dbItems = databaseHelper.getFeedItems(
            feedFilter = FeedFilter.Timeline,
            pageSize = 10,
            showReadItems = true,
            sortOrder = FeedOrder.NEWEST_FIRST,
        )
        val dbItem = dbItems.first { it.url_hash == item.id }
        assertEquals(true, dbItem.is_bookmarked)
        assertEquals(true, dbItem.is_read)
    }

    @Test
    fun `markAllAboveAsRead marks unread items before target`() = runTest(testDispatcher) {
        val viewModel = getViewModel()
        val databaseHelper = getDatabaseHelper()

        val feedSource = createFeedSource(id = "source-5", title = "Source 5")
        insertFeedSources(databaseHelper, feedSource)

        val item1 = createFeedItem(
            id = "above-1",
            title = "Mark Above",
            feedSource = feedSource,
            pubDateMillis = 3000,
            isRead = true,
        )
        val item2 = createFeedItem(
            id = "above-2",
            title = "Mark Above",
            feedSource = feedSource,
            pubDateMillis = 2000,
        )
        val item3 = createFeedItem(
            id = "above-3",
            title = "Mark Above",
            feedSource = feedSource,
            pubDateMillis = 1000,
        )
        databaseHelper.insertFeedItems(listOf(item1, item2, item3), lastSyncTimestamp = 0)
        databaseHelper.updateReadStatus(FeedItemId(item1.id), true)
        viewModel.updateSearchQuery("Mark")

        advanceTimeBy(500.milliseconds)
        advanceUntilIdle()

        viewModel.markAllAboveAsRead(item3.id)
        advanceUntilIdle()

        val dbItems = databaseHelper.getFeedItems(
            feedFilter = FeedFilter.Timeline,
            pageSize = 10,
            showReadItems = true,
            sortOrder = FeedOrder.NEWEST_FIRST,
        )
        val itemsById = dbItems.associateBy { it.url_hash }
        assertEquals(true, itemsById.getValue(item1.id).is_read)
        assertEquals(true, itemsById.getValue(item2.id).is_read)
        assertEquals(false, itemsById.getValue(item3.id).is_read)
    }

    @Test
    fun `markAllBelowAsRead marks unread items after target`() = runTest(testDispatcher) {
        val viewModel = getViewModel()
        val databaseHelper = getDatabaseHelper()

        val feedSource = createFeedSource(id = "source-6", title = "Source 6")
        insertFeedSources(databaseHelper, feedSource)

        val item1 = createFeedItem(
            id = "below-1",
            title = "Mark Below",
            feedSource = feedSource,
            pubDateMillis = 3000,
        )
        val item2 = createFeedItem(
            id = "below-2",
            title = "Mark Below",
            feedSource = feedSource,
            pubDateMillis = 2000,
        )
        val item3 = createFeedItem(
            id = "below-3",
            title = "Mark Below",
            feedSource = feedSource,
            pubDateMillis = 1000,
        )
        databaseHelper.insertFeedItems(listOf(item1, item2, item3), lastSyncTimestamp = 0)
        viewModel.updateSearchQuery("Mark")

        advanceTimeBy(500.milliseconds)
        advanceUntilIdle()

        viewModel.markAllBelowAsRead(item2.id)
        advanceUntilIdle()

        val dbItems = databaseHelper.getFeedItems(
            feedFilter = FeedFilter.Timeline,
            pageSize = 10,
            showReadItems = true,
            sortOrder = FeedOrder.NEWEST_FIRST,
        )
        val itemsById = dbItems.associateBy { it.url_hash }
        assertEquals(false, itemsById.getValue(item1.id).is_read)
        assertEquals(false, itemsById.getValue(item2.id).is_read)
        assertEquals(true, itemsById.getValue(item3.id).is_read)
    }

    @Test
    fun `errorState maps repository errors to UI errors`() = runTest(testDispatcher) {
        val viewModel = getViewModel()
        val feedStateRepository = getFeedStateRepository()

        viewModel.errorState.test {
            val dbJob = launch {
                feedStateRepository.emitErrorState(DatabaseError(DatabaseErrorCode.PaginationFailed))
            }
            advanceUntilIdle()
            assertEquals(UIErrorState.DatabaseError(errorCode = DatabaseErrorCode.PaginationFailed), awaitItem())
            dbJob.cancel()

            val syncJob = launch {
                feedStateRepository.emitErrorState(SyncError(FeedSyncError.MarkItemsAsReadFailed))
            }
            advanceUntilIdle()
            assertEquals(UIErrorState.SyncError(errorCode = FeedSyncError.MarkItemsAsReadFailed), awaitItem())
            syncJob.cancel()

            val deleteJob = launch {
                feedStateRepository.emitErrorState(DeleteFeedSourceError())
            }
            advanceUntilIdle()
            assertEquals(UIErrorState.DeleteFeedSourceError, awaitItem())
            deleteJob.cancel()
        }
    }

    @Test
    fun `search navigation uses displayed order without home items`() = runTest(testDispatcher) {
        val items = seedNavigationItems()
        val viewModel = getViewModel()
        viewModel.updateSearchQuery("NavigationMatch")
        advanceTimeBy(500.milliseconds)
        advanceUntilIdle()

        val displayed = assertIs<SearchState.DataFound>(viewModel.searchState.value).items
        assertEquals(items.map { it.id }, displayed.map { it.id })
        assertNavigationOrder(displayed)
    }

    @Test
    fun `reset clears search navigation immediately and cancels updates`() = runTest(testDispatcher) {
        val items = seedNavigationItems()
        val viewModel = getViewModel()
        viewModel.updateSearchQuery("NavigationMatch")
        advanceTimeBy(500.milliseconds)
        advanceUntilIdle()
        assertNavigationOrder(items)

        viewModel.resetSearch()
        assertEquals(SearchState.EmptyState, viewModel.searchState.value)
        assertNull(get<ArticleNavigationRepository>().getArticlePosition(items.first().id))
        getDatabaseHelper().updateReadStatus(FeedItemId(items.first().id), true)
        advanceTimeBy(500.milliseconds)
        advanceUntilIdle()
        assertEquals(SearchState.EmptyState, viewModel.searchState.value)
        assertNull(get<ArticleNavigationRepository>().getArticlePosition(items.first().id))
    }

    @Test
    fun `blank query clears search navigation after debounce`() = runTest(testDispatcher) {
        assertBlankQueryClearsNavigation("")
    }

    @Test
    fun `whitespace query clears search navigation after debounce`() = runTest(testDispatcher) {
        assertBlankQueryClearsNavigation("   ")
    }

    @Test
    fun `no matches clear the previous search navigation`() = runTest(testDispatcher) {
        val items = seedNavigationItems()
        val viewModel = getViewModel()
        viewModel.updateSearchQuery("NavigationMatch")
        advanceTimeBy(500.milliseconds)
        advanceUntilIdle()
        assertNavigationOrder(items)

        viewModel.updateSearchQuery("NoMatches")
        advanceTimeBy(500.milliseconds)
        advanceUntilIdle()
        assertEquals(SearchState.NoDataFound("NoMatches"), viewModel.searchState.value)
        assertNull(get<ArticleNavigationRepository>().getArticlePosition(items.first().id))
    }

    @Test
    fun `filter replaces search navigation membership`() = runTest(testDispatcher) {
        val items = seedNavigationItems()
        val bookmarked = items.last()
        getDatabaseHelper().updateBookmarkStatus(FeedItemId(bookmarked.id), true)
        val viewModel = getViewModel()
        viewModel.updateSearchQuery("NavigationMatch")
        advanceTimeBy(500.milliseconds)
        advanceUntilIdle()
        assertNavigationOrder(items)

        viewModel.updateSearchFilter(SearchFilter.Bookmarks)
        advanceUntilIdle()
        val displayed = assertIs<SearchState.DataFound>(viewModel.searchState.value).items
        assertEquals(listOf(bookmarked.id), displayed.map { it.id })
        assertNavigationOrder(displayed)
        assertNull(get<ArticleNavigationRepository>().getArticlePosition(items.first().id))
    }

    @Test
    fun `read mutation preserves All search order and updates displayed flags`() = runTest(testDispatcher) {
        val items = seedNavigationItems()
        val viewModel = getViewModel()
        viewModel.updateSearchQuery("NavigationMatch")
        advanceTimeBy(500.milliseconds)
        advanceUntilIdle()

        viewModel.onReadStatusClick(FeedItemId(items.first().id), read = true)
        advanceUntilIdle()
        val displayed = assertIs<SearchState.DataFound>(viewModel.searchState.value).items
        assertEquals(items.map { it.id }, displayed.map { it.id })
        assertEquals(true, displayed.first().isRead)
        assertNavigationOrder(displayed)
    }

    @Test
    fun `bookmark removal clears Bookmarks search navigation`() = runTest(testDispatcher) {
        val item = seedNavigationItems().first()
        getDatabaseHelper().updateBookmarkStatus(FeedItemId(item.id), true)
        val viewModel = getViewModel()
        viewModel.updateSearchFilter(SearchFilter.Bookmarks)
        viewModel.updateSearchQuery("NavigationMatch")
        advanceTimeBy(500.milliseconds)
        advanceUntilIdle()
        assertNavigationOrder(listOf(item))

        viewModel.onBookmarkClick(FeedItemId(item.id), bookmarked = false)
        advanceUntilIdle()
        assertEquals(SearchState.NoDataFound("NavigationMatch"), viewModel.searchState.value)
        assertNull(get<ArticleNavigationRepository>().getArticlePosition(item.id))
    }

    @Test
    fun `disposing search view model clears navigation and stops publication`() = runTest(testDispatcher) {
        val items = seedNavigationItems()
        val viewModel = getViewModel()
        val store = ViewModelStore()
        store.put("search-navigation", viewModel)
        viewModel.updateSearchQuery("NavigationMatch")
        advanceTimeBy(500.milliseconds)
        advanceUntilIdle()
        assertNavigationOrder(items)

        store.clear()
        assertNull(get<ArticleNavigationRepository>().getArticlePosition(items.first().id))
        getDatabaseHelper().updateReadStatus(FeedItemId(items.first().id), true)
        advanceUntilIdle()
        assertNull(get<ArticleNavigationRepository>().getArticlePosition(items.first().id))
    }

    private suspend fun seedNavigationItems(): List<FeedItem> {
        val source = createFeedSource(id = "navigation-source", title = "Navigation Feed")
        val databaseHelper = getDatabaseHelper()
        insertFeedSources(databaseHelper, source)
        val items = listOf(
            createFeedItem("navigation-a", "NavigationMatch A", source, pubDateMillis = 2000),
            createFeedItem("navigation-b", "NavigationMatch B", source, pubDateMillis = 1000),
        )
        databaseHelper.insertFeedItems(items, lastSyncTimestamp = 0)
        return items
    }

    private suspend fun assertNavigationOrder(items: List<FeedItem>) {
        val navigation = get<ArticleNavigationRepository>()
        items.forEachIndexed { index, item ->
            assertEquals(ArticlePosition(index + 1, items.size), navigation.getArticlePosition(item.id))
            assertEquals(items.getOrNull(index - 1)?.id, navigation.getPreviousArticle(item.id)?.id)
            assertEquals(items.getOrNull(index + 1)?.id, navigation.getNextArticle(item.id)?.id)
        }
    }

    private suspend fun TestScope.assertBlankQueryClearsNavigation(query: String) {
        val items = seedNavigationItems()
        val viewModel = getViewModel()
        viewModel.updateSearchQuery("NavigationMatch")
        advanceTimeBy(500.milliseconds)
        advanceUntilIdle()
        assertNavigationOrder(items)
        viewModel.updateSearchQuery(query)
        advanceTimeBy(500.milliseconds)
        advanceUntilIdle()
        assertEquals(SearchState.EmptyState, viewModel.searchState.value)
        assertNull(get<ArticleNavigationRepository>().getArticlePosition(items.first().id))
    }

    private suspend fun insertFeedSources(databaseHelper: DatabaseHelper, vararg sources: FeedSource) {
        val categories = sources.mapNotNull { it.category }.distinctBy { it.id }
        if (categories.isNotEmpty()) {
            databaseHelper.insertCategories(categories)
        }
        databaseHelper.insertFeedSource(
            sources.map { source ->
                ParsedFeedSource(
                    id = source.id,
                    url = source.url,
                    title = source.title,
                    category = source.category,
                    logoUrl = source.logoUrl,
                    websiteUrl = source.websiteUrl,
                )
            },
        )
    }

    @Test
    fun `query change cancels queued bulk actions from the previous search`() = runTest(testDispatcher) {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            listOf(true, false).forEach { markAbove ->
                val viewModel = getViewModel()
                val databaseHelper = getDatabaseHelper()
                val source = createFeedSource(id = "queued-$markAbove", title = "Queued source")
                insertFeedSources(databaseHelper, source)
                val item = createFeedItem(
                    id = "queued-item-$markAbove",
                    title = "Previous query",
                    feedSource = source,
                    pubDateMillis = 1000,
                )
                databaseHelper.insertFeedItems(listOf(item), lastSyncTimestamp = 0)
                viewModel.updateSearchQuery("Previous")
                advanceTimeBy(500.milliseconds)
                runCurrent()
                assertIs<SearchState.DataFound>(viewModel.searchState.value)
                if (markAbove) viewModel.markAllAboveAsRead(item.id) else viewModel.markAllBelowAsRead(item.id)
                viewModel.updateSearchQuery("Next")
                runCurrent()
                val stored = databaseHelper.getFeedItems(
                    feedFilter = FeedFilter.Timeline,
                    pageSize = 10,
                    showReadItems = true,
                    sortOrder = FeedOrder.NEWEST_FIRST,
                ).single { it.url_hash == item.id }
                assertEquals(false, stored.is_read)
            }
        } finally {
            Dispatchers.setMain(testDispatcher)
        }
    }

    private fun createFeedSource(
        id: String,
        title: String,
        category: FeedSourceCategory? = null,
    ) = FeedSource(
        id = id,
        url = "https://example.com/$id/feed.xml",
        title = title,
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

    private fun createFeedItem(
        id: String,
        title: String,
        feedSource: FeedSource,
        pubDateMillis: Long,
        subtitle: String? = null,
        isRead: Boolean = false,
        isBookmarked: Boolean = false,
    ) = FeedItem(
        id = id,
        url = "https://example.com/articles/$id",
        title = title,
        subtitle = subtitle,
        content = null,
        imageUrl = null,
        feedSource = feedSource,
        pubDateMillis = pubDateMillis,
        isRead = isRead,
        dateString = null,
        commentsUrl = null,
        isBookmarked = isBookmarked,
    )

    private fun getViewModel(): SearchViewModel = get()

    private fun getFeedStateRepository(): FeedStateRepository = get()

    private fun getDatabaseHelper(): DatabaseHelper = get()
}

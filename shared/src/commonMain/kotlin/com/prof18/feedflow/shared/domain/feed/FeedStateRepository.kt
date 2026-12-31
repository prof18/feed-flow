package com.prof18.feedflow.shared.domain.feed

import co.touchlab.kermit.Logger
import com.prof18.feedflow.core.model.DownloadingOlderArticlesStatus
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedItem
import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.model.FeedOrder
import com.prof18.feedflow.core.model.FeedUpdateStatus
import com.prof18.feedflow.core.model.FinishedFeedUpdateStatus
import com.prof18.feedflow.core.model.NoFeedSourcesStatus
import com.prof18.feedflow.core.model.StartedFeedUpdateStatus
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.db.SelectFeeds
import com.prof18.feedflow.shared.data.FeedAppearanceSettingsRepository
import com.prof18.feedflow.shared.data.SettingsRepository
import com.prof18.feedflow.shared.domain.FeedDateFormatter
import com.prof18.feedflow.shared.domain.mappers.toFeedItem
import com.prof18.feedflow.shared.presentation.model.DatabaseError
import com.prof18.feedflow.shared.presentation.model.ErrorState
import com.prof18.feedflow.shared.presentation.model.FeedListState
import com.prof18.feedflow.shared.presentation.model.UnreadCount
import com.prof18.feedflow.shared.utils.executeWithRetry
import com.prof18.feedflow.shared.utils.mapState
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.prof18.feedflow.core.model.DatabaseError as DatabaseErrorCode

internal class FeedStateRepository(
    private val databaseHelper: DatabaseHelper,
    private val logger: Logger,
    private val settingsRepository: SettingsRepository,
    private val feedAppearanceSettingsRepository: FeedAppearanceSettingsRepository,
    private val dateFormatter: FeedDateFormatter,
) {
    private val errorMutableState: MutableSharedFlow<ErrorState> = MutableSharedFlow()
    val errorState = errorMutableState.asSharedFlow()

    // Starts as loading: until the launch decides what to show, an empty list must not read as "nothing to read".
    private val updateMutableState: MutableStateFlow<FeedUpdateStatus> = MutableStateFlow(
        StartedFeedUpdateStatus,
    )
    val updateState = updateMutableState.asStateFlow()

    private val feedListMutableState = MutableStateFlow(FeedListState())
    val feedListState: StateFlow<FeedListState> = feedListMutableState.asStateFlow()
    val feedState: StateFlow<ImmutableList<FeedItem>> = feedListState.mapState { it.items }
    val currentFeedFilter: StateFlow<FeedFilter> = feedListState.mapState { it.feedFilter }

    private val mutableFeedListVersion: MutableStateFlow<Long> = MutableStateFlow(0L)
    val feedListVersion = mutableFeedListVersion.asStateFlow()

    private val pendingNewArticlesMutableState = MutableStateFlow(0)
    val pendingNewArticlesState: StateFlow<Int> = pendingNewArticlesMutableState.asStateFlow()

    private val isFeedListAwayFromTop = MutableStateFlow(false)
    private val hasDeferredFeedUpdate = MutableStateFlow(false)

    // Newest page at the last reload: with oldest-first order the loaded list doesn't contain it,
    // and without this baseline every existing article past the loaded pages would count as new.
    private val newestPageAtReload = MutableStateFlow<List<SelectFeeds>>(emptyList())

    // Fetchers publish from background threads while feeds are selected on the main one. Holding this makes
    // "is this result still for the selected feed" and the write that follows one step. Never query under it.
    private val publishMutex = Mutex()
    private var lastFetchedPubDate: Long? = null
    private var lastFetchedUrlHash: String? = null
    private var hasMorePages: Boolean = true
    private var isLoadingMore: Boolean = false
    private var latestSelection: Int = 0

    suspend fun getFeeds() {
        reloadFeeds()
    }

    suspend fun reloadFeeds(keepListIfAwayFromTop: Boolean = false): Boolean {
        val listAtStart = publishMutex.withLock {
            pendingNewArticlesMutableState.update { 0 }
            feedListState.value
        }
        return try {
            val feedOrder = feedAppearanceSettingsRepository.feedOrder.value

            val feeds = executeWithRetry {
                databaseHelper.getFeedItems(
                    feedFilter = listAtStart.feedFilter,
                    pageSize = FEED_DB_PAGE_SIZE,
                    showReadItems = settingsRepository.showReadArticlesTimelineFlow.value,
                    sortOrder = feedOrder,
                )
            }
            if (keepListIfAwayFromTop && isHoldingScrolledList()) {
                // Scrolled away while the query ran: keep the list and leave the update deferred.
                refreshPendingNewArticlesCount()
                return true
            }
            val newestPage = if (feedOrder == FeedOrder.NEWEST_FIRST) {
                feeds
            } else {
                getNewestPage(listAtStart.feedFilter)
            }
            val items = feeds.toFeedItems()

            publishMutex.withLock {
                if (!listAtStart.isStillSelected()) return true
                hasDeferredFeedUpdate.update { false }
                pendingNewArticlesMutableState.update { 0 }
                newestPageAtReload.update { newestPage }
                updateCursor(feeds)
                if (feeds.isNotEmpty()) {
                    updateMutableState.update {
                        it as? DownloadingOlderArticlesStatus ?: FinishedFeedUpdateStatus
                    }
                }
                feedListMutableState.update { it.copy(items = items, isSwitchingFeed = false) }
                mutableFeedListVersion.update { it + 1 }
            }
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Throwable) {
            logger.d(e) { "Something wrong while getting data from Database" }
            publishMutex.withLock {
                if (!listAtStart.isStillSelected()) return true
                feedListMutableState.update { it.copy(isSwitchingFeed = false) }
            }
            errorMutableState.emit(DatabaseError(DatabaseErrorCode.FeedRetrievalFailed))
            false
        }
    }

    private fun FeedListState.isStillSelected(): Boolean = switchId == feedListState.value.switchId

    private fun List<SelectFeeds>.toFeedItems(): ImmutableList<FeedItem> {
        val settings = feedAppearanceSettingsRepository.getFeedItemMappingSettings()
        val formatDate by lazy(LazyThreadSafetyMode.NONE) {
            dateFormatter.forPage(settings.dateFormat, settings.timeFormat)
        }
        return map { item -> item.toFeedItem(settings) { formatDate(it) } }.toImmutableList()
    }

    // Ends the launch loading state when no fetch runs on launch; a fetch that already moved it on is left alone.
    fun finishLaunchLoading() {
        updateMutableState.compareAndSet(StartedFeedUpdateStatus, FinishedFeedUpdateStatus)
    }

    // For feeds saved without a fetch, like an OPML import: Home would keep saying there are none until a refresh.
    suspend fun clearNoFeedSourcesStatus() {
        if (databaseHelper.getFeedSources().isNotEmpty()) {
            updateMutableState.compareAndSet(NoFeedSourcesStatus, FinishedFeedUpdateStatus)
        }
    }

    // Returns true when a fetch was held back while the list was scrolled and the list is now back at the top.
    fun setFeedListAwayFromTop(isAwayFromTop: Boolean): Boolean {
        val wasAwayFromTop = isFeedListAwayFromTop.getAndUpdate { isAwayFromTop }
        return wasAwayFromTop && !isAwayFromTop && hasDeferredFeedUpdate.value
    }

    // Fetchers publish through here so a refresh never replaces the list while the user is scrolled down.
    suspend fun publishFetchedFeeds() {
        // Set before reading the scroll flag: a concurrent return to the top then always sees it.
        hasDeferredFeedUpdate.update { true }
        if (isHoldingScrolledList()) {
            refreshPendingNewArticlesCount()
        } else {
            reloadFeeds(keepListIfAwayFromTop = true)
        }
    }

    // An empty list has no scroll position to keep. The empty view replaces the list without
    // reporting a return to the top, so the last reported position can still say "away from top".
    private fun isHoldingScrolledList(): Boolean =
        isFeedListAwayFromTop.value && feedState.value.isNotEmpty()

    suspend fun refreshPendingNewArticlesCount() {
        try {
            val list: FeedListState
            val listVersion: Long
            val knownPage: List<SelectFeeds>
            publishMutex.withLock {
                list = feedListState.value
                // Every article would count as new against a list that is still empty.
                if (list.isSwitchingFeed) return
                listVersion = mutableFeedListVersion.value
                knownPage = newestPageAtReload.value
            }
            val knownIds = list.items.mapTo(hashSetOf()) { it.id } + knownPage.map { it.url_hash }
            // Reading articles moves older ones up into the newest page: those are not new.
            val oldestKnownDate = knownPage.lastOrNull()?.pub_date ?: Long.MIN_VALUE
            val feeds = getNewestPage(list.feedFilter)
            publishMutex.withLock {
                if (!list.isStillSelected() || mutableFeedListVersion.value != listVersion) return
                pendingNewArticlesMutableState.update {
                    feeds.count { it.url_hash !in knownIds && (it.pub_date ?: oldestKnownDate) > oldestKnownDate }
                }
            }
        } catch (_: Throwable) {
            // The pill is best-effort and must not turn a successful refresh into an error.
        }
    }

    private suspend fun getNewestPage(feedFilter: FeedFilter): List<SelectFeeds> = executeWithRetry {
        databaseHelper.getFeedItems(
            feedFilter = feedFilter,
            pageSize = FEED_DB_PAGE_SIZE,
            showReadItems = settingsRepository.showReadArticlesTimelineFlow.value,
            sortOrder = FeedOrder.NEWEST_FIRST,
        )
    }

    suspend fun loadMoreFeeds() {
        val listAtStart: FeedListState
        val cursorPubDate: Long?
        val cursorUrlHash: String?
        publishMutex.withLock {
            if (!hasMorePages || isLoadingMore) return
            isLoadingMore = true
            listAtStart = feedListState.value
            cursorPubDate = lastFetchedPubDate
            cursorUrlHash = lastFetchedUrlHash
        }
        try {
            val feedOrder = feedAppearanceSettingsRepository.feedOrder.value
            val feeds = executeWithRetry {
                databaseHelper.getFeedItems(
                    feedFilter = listAtStart.feedFilter,
                    pageSize = FEED_DB_PAGE_SIZE,
                    showReadItems = settingsRepository.showReadArticlesTimelineFlow.value,
                    sortOrder = feedOrder,
                    lastPubDate = cursorPubDate,
                    lastUrlHash = cursorUrlHash,
                )
            }
            val newItems = feeds.toFeedItems()
            publishMutex.withLock {
                if (!listAtStart.isStillSelected()) return
                updateCursor(feeds)
                updateFeedState(incrementListVersion = false) { currentItems ->
                    (currentItems + newItems).toImmutableList()
                }
            }
        } catch (e: Throwable) {
            logger.d(e) { "Something wrong while getting data from Database" }
            if (listAtStart.isStillSelected()) {
                errorMutableState.emit(DatabaseError(DatabaseErrorCode.PaginationFailed))
            }
        } finally {
            if (listAtStart.isStillSelected()) {
                isLoadingMore = false
            }
        }
    }

    // Only ever called after a successful query: a failed one must leave the cursor pointing at
    // the list the user is still looking at, otherwise the next page restarts from the top and is
    // appended as duplicates. See docs/PAGINATION.md.
    private fun updateCursor(fetchedRows: List<SelectFeeds>) {
        hasMorePages = fetchedRows.size == FEED_DB_PAGE_SIZE.toInt()
        val lastRow = fetchedRows.lastOrNull()
        lastFetchedPubDate = lastRow?.pub_date
        lastFetchedUrlHash = lastRow?.url_hash
    }

    suspend fun updateFeedFilter(feedFilter: FeedFilter, beforeLoad: suspend () -> Unit = {}) {
        select(beforeLoad) { feedFilter }
    }

    suspend fun updateFeedSourceFilter(feedSourceId: String, beforeLoad: suspend () -> Unit = {}) {
        select(beforeLoad) { databaseHelper.getFeedSource(feedSourceId)?.let { FeedFilter.Source(it) } }
    }

    suspend fun updateCategoryFilter(categoryId: String, beforeLoad: suspend () -> Unit = {}) {
        select(beforeLoad) { databaseHelper.getFeedSourceCategory(categoryId)?.let { FeedFilter.Category(it) } }
    }

    // Looking up the filter and [beforeLoad] can take long enough for another feed to be selected meanwhile.
    // The last selection wins, but [beforeLoad] always runs: it can hold the only copy of data to save.
    private suspend fun select(beforeLoad: suspend () -> Unit, lookUpFilter: suspend () -> FeedFilter?) {
        latestSelection++
        val selection = latestSelection
        val newFilter = lookUpFilter()
        if (newFilter != null && selection == latestSelection) {
            switchTo(newFilter)
        }
        beforeLoad()
        if (selection == latestSelection) {
            getFeeds()
        }
    }

    private suspend fun switchTo(newFilter: FeedFilter) = publishMutex.withLock {
        if (currentFeedFilter.value.selectsSameFeedsAs(newFilter)) {
            feedListMutableState.update { it.copy(feedFilter = newFilter) }
            return@withLock
        }
        // The cleared list has no next page until the first one is loaded.
        lastFetchedPubDate = null
        lastFetchedUrlHash = null
        hasMorePages = false
        isLoadingMore = false
        // The new list opens at the top; the old position must not hold back a sync.
        isFeedListAwayFromTop.value = false
        newestPageAtReload.update { emptyList() }
        pendingNewArticlesMutableState.update { 0 }
        feedListMutableState.update {
            FeedListState(switchId = it.switchId + 1, feedFilter = newFilter, isSwitchingFeed = true)
        }
        mutableFeedListVersion.update { it + 1 }
    }

    // Not equality: a filter carries a copy of its feed or category, which changes on every sync or rename.
    private fun FeedFilter.selectsSameFeedsAs(other: FeedFilter): Boolean = when (this) {
        is FeedFilter.Source -> other is FeedFilter.Source && feedSource.id == other.feedSource.id
        is FeedFilter.Category -> other is FeedFilter.Category && feedCategory.id == other.feedCategory.id
        FeedFilter.Timeline, FeedFilter.Read, FeedFilter.Bookmarks, FeedFilter.Uncategorized -> this == other
    }

    fun getUnreadFeedCountFlow(): Flow<UnreadCount> =
        feedListState.distinctUntilChangedBy { it.switchId }.flatMapLatest { state ->
            databaseHelper.getUnreadFeedCountFlow(
                feedFilter = state.feedFilter,
            ).map { UnreadCount(switchId = state.switchId, count = it) }
        }

    fun updateCurrentFilterName(newName: String) {
        feedListMutableState.update { state ->
            val currentFilter = state.feedFilter
            if (currentFilter is FeedFilter.Source) {
                state.copy(feedFilter = FeedFilter.Source(currentFilter.feedSource.copy(title = newName)))
            } else {
                state
            }
        }
    }

    fun markAsRead(itemsToUpdates: HashSet<FeedItemId>) {
        if (itemsToUpdates.isEmpty()) return
        val ids = itemsToUpdates.mapTo(hashSetOf()) { it.id }
        val hideReadItems = settingsRepository.getEffectiveHideReadItems()
        val currentFilter = currentFeedFilter.value
        val shouldRemoveReadItems = hideReadItems && currentFilter != FeedFilter.Read
        updateFeedState(incrementListVersion = shouldRemoveReadItems) { currentItems ->
            if (shouldRemoveReadItems) {
                return@updateFeedState currentItems.filterNot { it.id in ids }.toImmutableList()
            }

            // The delayed write can revisit rows already marked by scrolling.
            val updated = currentItems.toPersistentList().builder()
            for (index in currentItems.indices) {
                val item = currentItems[index]
                if (!item.isRead && item.id in ids) {
                    updated[index] = item.copy(isRead = true)
                }
            }
            updated.build()
        }
    }

    fun reapplyAutoHideToCurrentList() {
        if (!settingsRepository.getEffectiveHideReadItems() || currentFeedFilter.value == FeedFilter.Read) return
        val readIds = feedState.value.filter { it.isRead }.map { FeedItemId(it.id) }.toHashSet()
        if (readIds.isNotEmpty()) {
            markAsRead(readIds)
        }
    }

    fun getItemsAbove(targetItemId: String): List<FeedItemId> {
        val currentItems = feedState.value
        val targetIndex = currentItems.indexOfFirst { it.id == targetItemId }

        if (targetIndex == -1) return emptyList()

        return currentItems.subList(0, targetIndex + 1)
            .filter { !it.isRead }
            .map { FeedItemId(it.id) }
    }

    fun getItemsBelow(targetItemId: String): List<FeedItemId> {
        val currentItems = feedState.value
        val targetIndex = currentItems.indexOfFirst { it.id == targetItemId }

        if (targetIndex == -1) return emptyList()

        return currentItems.subList(targetIndex, currentItems.size)
            .filter { !it.isRead }
            .map { FeedItemId(it.id) }
    }

    fun getCurrentFeedFilter(): FeedFilter =
        currentFeedFilter.value

    fun updateBookmarkStatus(feedItemId: FeedItemId, isBookmarked: Boolean) {
        updateFeedState { currentItems ->
            currentItems.mapNotNull { feedItem ->
                if (feedItem.id == feedItemId.id) {
                    if (currentFeedFilter.value == FeedFilter.Bookmarks && !isBookmarked) {
                        null
                    } else {
                        feedItem.copy(isBookmarked = isBookmarked)
                    }
                } else {
                    feedItem
                }
            }.toImmutableList()
        }
    }

    fun updateReadStatus(feedItemId: FeedItemId, isRead: Boolean) {
        val hideReadItems = settingsRepository.getEffectiveHideReadItems()
        val currentFilter = currentFeedFilter.value
        updateFeedState { currentItems ->
            currentItems.mapNotNull { feedItem ->
                if (feedItem.id == feedItemId.id) {
                    if (currentFilter == FeedFilter.Read && !isRead) {
                        null
                    } else {
                        val updatedItem = feedItem.copy(isRead = isRead)
                        if (hideReadItems && isRead && currentFilter != FeedFilter.Read) {
                            null
                        } else {
                            updatedItem
                        }
                    }
                } else {
                    feedItem
                }
            }.toImmutableList()
        }
    }

    fun markItemsAboveAsRead(targetItemId: String) {
        val hideReadItems = settingsRepository.getEffectiveHideReadItems()
        val currentFilter = currentFeedFilter.value
        updateFeedState { currentItems ->
            val targetIndex = currentItems.indexOfFirst { it.id == targetItemId }
            if (targetIndex == -1) {
                currentItems
            } else {
                currentItems.mapIndexedNotNull { index, feedItem ->
                    if (index < targetIndex && !feedItem.isRead) {
                        val updatedItem = feedItem.copy(isRead = true)
                        if (hideReadItems && currentFilter != FeedFilter.Read) {
                            null
                        } else {
                            updatedItem
                        }
                    } else {
                        feedItem
                    }
                }.toImmutableList()
            }
        }
    }

    fun markItemsBelowAsRead(targetItemId: String) {
        val hideReadItems = settingsRepository.getEffectiveHideReadItems()
        val currentFilter = currentFeedFilter.value
        updateFeedState { currentItems ->
            val targetIndex = currentItems.indexOfFirst { it.id == targetItemId }
            if (targetIndex == -1) {
                currentItems
            } else {
                currentItems.mapIndexedNotNull { index, feedItem ->
                    if (index > targetIndex && !feedItem.isRead) {
                        val updatedItem = feedItem.copy(isRead = true)
                        if (hideReadItems && currentFilter != FeedFilter.Read) {
                            null
                        } else {
                            updatedItem
                        }
                    } else {
                        feedItem
                    }
                }.toImmutableList()
            }
        }
    }

    fun emitUpdateStatus(status: FeedUpdateStatus) {
        updateMutableState.update {
            status
        }
    }

    // A refresh can run meanwhile, and its own progress matters more.
    fun emitBacklogStatus(status: DownloadingOlderArticlesStatus) {
        updateMutableState.update { if (it.isLoading()) it else status }
    }

    fun finishBacklogStatus() {
        updateMutableState.update { if (it is DownloadingOlderArticlesStatus) FinishedFeedUpdateStatus else it }
    }

    suspend fun emitErrorState(errorState: ErrorState) {
        errorMutableState.emit(errorState)
    }

    suspend fun getNextArticle(currentArticleId: String): FeedItem? {
        val currentList = feedState.value
        val currentIndex = currentList.indexOfFirst { it.id == currentArticleId }
        if (currentIndex == -1) return null

        val nextIndex = currentIndex + 1
        if (nextIndex < currentList.size) {
            val shouldLoadMore = nextIndex >= currentList.size - PAGINATION_THRESHOLD
            if (shouldLoadMore) {
                loadMoreFeeds()
            }
            return currentList.getOrNull(nextIndex)
        }
        return null
    }

    fun getPreviousArticle(currentArticleId: String): FeedItem? {
        val currentList = feedState.value
        val currentIndex = currentList.indexOfFirst { it.id == currentArticleId }
        if (currentIndex == -1 || currentIndex == 0) return null
        return currentList.getOrNull(currentIndex - 1)
    }

    fun getArticlePosition(currentArticleId: String): ArticlePosition? {
        val currentList = feedState.value
        val currentIndex = currentList.indexOfFirst { it.id == currentArticleId }
        if (currentIndex == -1) return null
        return ArticlePosition(
            currentPosition = currentIndex + 1,
            totalArticles = currentList.size,
        )
    }

    private fun updateFeedState(
        incrementListVersion: Boolean = true,
        transform: (ImmutableList<FeedItem>) -> ImmutableList<FeedItem>,
    ) {
        feedListMutableState.update { state ->
            val items = transform(state.items)
            if (items === state.items) state else state.copy(items = items)
        }
        if (incrementListVersion) {
            mutableFeedListVersion.update { it + 1 }
        }
    }

    companion object {
        internal const val FEED_DB_PAGE_SIZE = 40L
        private const val PAGINATION_THRESHOLD = 5
    }
}

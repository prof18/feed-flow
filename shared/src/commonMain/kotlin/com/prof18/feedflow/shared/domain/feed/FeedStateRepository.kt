package com.prof18.feedflow.shared.domain.feed

import co.touchlab.kermit.Logger
import com.prof18.feedflow.core.domain.DateFormatter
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
import com.prof18.feedflow.shared.domain.mappers.toFeedItem
import com.prof18.feedflow.shared.presentation.model.DatabaseError
import com.prof18.feedflow.shared.presentation.model.ErrorState
import com.prof18.feedflow.shared.utils.executeWithRetry
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import com.prof18.feedflow.core.model.DatabaseError as DatabaseErrorCode

internal class FeedStateRepository(
    private val databaseHelper: DatabaseHelper,
    private val logger: Logger,
    private val settingsRepository: SettingsRepository,
    private val feedAppearanceSettingsRepository: FeedAppearanceSettingsRepository,
    private val dateFormatter: DateFormatter,
) {
    private val errorMutableState: MutableSharedFlow<ErrorState> = MutableSharedFlow()
    val errorState = errorMutableState.asSharedFlow()

    // Starts as loading: until the launch decides what to show, an empty list must not read as "nothing to read".
    private val updateMutableState: MutableStateFlow<FeedUpdateStatus> = MutableStateFlow(
        StartedFeedUpdateStatus,
    )
    val updateState = updateMutableState.asStateFlow()

    private val mutableFeedState: MutableStateFlow<ImmutableList<FeedItem>> = MutableStateFlow(persistentListOf())
    val feedState = mutableFeedState.asStateFlow()

    private val mutableFeedListVersion: MutableStateFlow<Long> = MutableStateFlow(0L)
    val feedListVersion = mutableFeedListVersion.asStateFlow()

    private val pendingNewArticlesMutableState = MutableStateFlow(0)
    val pendingNewArticlesState: StateFlow<Int> = pendingNewArticlesMutableState.asStateFlow()

    private val isFeedListAwayFromTop = MutableStateFlow(false)
    private val hasDeferredFeedUpdate = MutableStateFlow(false)

    // Newest page at the last reload: with oldest-first order the loaded list doesn't contain it,
    // and without this baseline every existing article past the loaded pages would count as new.
    private val newestPageIdsAtReload = MutableStateFlow<Set<String>>(emptySet())

    private val currentFeedFilterMutableState: MutableStateFlow<FeedFilter> = MutableStateFlow(FeedFilter.Timeline)
    val currentFeedFilter: StateFlow<FeedFilter> = currentFeedFilterMutableState.asStateFlow()

    private var lastFetchedPubDate: Long? = null
    private var lastFetchedUrlHash: String? = null
    private var hasMorePages: Boolean = true
    private var isLoadingMore: Boolean = false

    suspend fun getFeeds() {
        reloadFeeds()
    }

    suspend fun reloadFeeds(keepListIfAwayFromTop: Boolean = false): Boolean {
        pendingNewArticlesMutableState.update { 0 }
        return try {
            val feedOrder = feedAppearanceSettingsRepository.getFeedOrder()
            val feedFilter = currentFeedFilterMutableState.value

            val feeds = executeWithRetry {
                databaseHelper.getFeedItems(
                    feedFilter = feedFilter,
                    pageSize = FEED_DB_PAGE_SIZE,
                    showReadItems = settingsRepository.getShowReadArticlesTimeline(),
                    sortOrder = feedOrder,
                )
            }
            if (keepListIfAwayFromTop && isHoldingScrolledList()) {
                // Scrolled away while the query ran: keep the list and leave the update deferred.
                refreshPendingNewArticlesCount()
                return true
            }
            val newestPageIds = if (feedOrder == FeedOrder.NEWEST_FIRST) {
                feeds.mapTo(hashSetOf()) { it.url_hash }
            } else {
                getNewestPage(feedFilter).mapTo(hashSetOf()) { it.url_hash }
            }
            hasDeferredFeedUpdate.update { false }
            newestPageIdsAtReload.update { newestPageIds }
            updateCursor(feeds)
            val settings = feedAppearanceSettingsRepository.getFeedItemMappingSettings()

            if (feeds.isNotEmpty()) {
                updateMutableState.update { FinishedFeedUpdateStatus }
            }
            updateFeedState {
                feeds.map {
                    it.toFeedItem(
                        dateFormatter = dateFormatter,
                        settings = settings,
                    )
                }.toImmutableList()
            }
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Throwable) {
            logger.d(e) { "Something wrong while getting data from Database" }
            errorMutableState.emit(DatabaseError(DatabaseErrorCode.FeedRetrievalFailed))
            false
        }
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
            val feedFilter = currentFeedFilterMutableState.value
            val feedListVersion = mutableFeedListVersion.value
            val visibleIds = feedState.value.map { it.id }.toHashSet()
            val knownIds = newestPageIdsAtReload.value
            val feeds = getNewestPage(feedFilter)
            if (currentFeedFilterMutableState.value != feedFilter || mutableFeedListVersion.value != feedListVersion) {
                return
            }
            pendingNewArticlesMutableState.update {
                feeds.count { it.url_hash !in visibleIds && it.url_hash !in knownIds }
            }
        } catch (_: Throwable) {
            // The pill is best-effort and must not turn a successful refresh into an error.
        }
    }

    private suspend fun getNewestPage(feedFilter: FeedFilter): List<SelectFeeds> = executeWithRetry {
        databaseHelper.getFeedItems(
            feedFilter = feedFilter,
            pageSize = FEED_DB_PAGE_SIZE,
            showReadItems = settingsRepository.getShowReadArticlesTimeline(),
            sortOrder = FeedOrder.NEWEST_FIRST,
        )
    }

    suspend fun loadMoreFeeds() {
        if (!hasMorePages || isLoadingMore) {
            return
        }
        isLoadingMore = true
        try {
            val feedOrder = feedAppearanceSettingsRepository.getFeedOrder()
            val feeds = executeWithRetry {
                databaseHelper.getFeedItems(
                    feedFilter = currentFeedFilterMutableState.value,
                    pageSize = FEED_DB_PAGE_SIZE,
                    showReadItems = settingsRepository.getShowReadArticlesTimeline(),
                    sortOrder = feedOrder,
                    lastPubDate = lastFetchedPubDate,
                    lastUrlHash = lastFetchedUrlHash,
                )
            }
            updateCursor(feeds)
            val settings = feedAppearanceSettingsRepository.getFeedItemMappingSettings()
            updateFeedState(incrementListVersion = false) { currentItems ->
                val newList = feeds.map {
                    it.toFeedItem(
                        dateFormatter = dateFormatter,
                        settings = settings,
                    )
                }.toImmutableList()
                (currentItems + newList).toImmutableList()
            }
        } catch (e: Throwable) {
            logger.d(e) { "Something wrong while getting data from Database" }
            errorMutableState.emit(DatabaseError(DatabaseErrorCode.PaginationFailed))
        } finally {
            isLoadingMore = false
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

    suspend fun updateFeedFilter(feedFilter: FeedFilter) {
        currentFeedFilterMutableState.update {
            feedFilter
        }
        getFeeds()
    }

    suspend fun updateFeedSourceFilter(feedSourceId: String) {
        val feedSource = databaseHelper.getFeedSource(feedSourceId)
        if (feedSource == null) {
            getFeeds()
            return
        }
        val newFeedFilter = FeedFilter.Source(
            feedSource = feedSource,
        )
        currentFeedFilterMutableState.update {
            newFeedFilter
        }
        getFeeds()
    }

    suspend fun updateCategoryFilter(categoryId: String) {
        val category = databaseHelper.getFeedSourceCategory(categoryId)
        if (category == null) {
            getFeeds()
            return
        }
        val newFeedFilter = FeedFilter.Category(
            feedCategory = category,
        )
        currentFeedFilterMutableState.update {
            newFeedFilter
        }
        getFeeds()
    }

    fun getUnreadFeedCountFlow(): Flow<Long> =
        currentFeedFilter.flatMapLatest { feedFilter ->
            databaseHelper.getUnreadFeedCountFlow(
                feedFilter = feedFilter,
            )
        }

    fun getUnreadTimelineCountFlow(): Flow<Long> =
        databaseHelper.getUnreadFeedCountFlow(
            feedFilter = FeedFilter.Timeline,
        )

    fun updateCurrentFilterName(newName: String) {
        val currentFilter = currentFeedFilter.value
        if (currentFilter is FeedFilter.Source) {
            currentFeedFilterMutableState.update {
                FeedFilter.Source(
                    feedSource = currentFilter.feedSource.copy(
                        title = newName,
                    ),
                )
            }
        }
    }

    fun markAsRead(itemsToUpdates: HashSet<FeedItemId>) {
        val hideReadItems = settingsRepository.getEffectiveHideReadItems()
        val currentFilter = currentFeedFilter.value
        val shouldRemoveReadItems = hideReadItems && currentFilter != FeedFilter.Read
        updateFeedState(incrementListVersion = shouldRemoveReadItems) { currentItems ->
            currentItems.mapNotNull { feedItem ->
                if (FeedItemId(feedItem.id) in itemsToUpdates) {
                    val updatedItem = feedItem.copy(isRead = true)
                    if (shouldRemoveReadItems) {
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

    suspend fun emitErrorState(errorState: ErrorState) {
        errorMutableState.emit(errorState)
    }

    suspend fun getNextArticle(currentArticleId: String): FeedItem? {
        val currentList = mutableFeedState.value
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
        val currentList = mutableFeedState.value
        val currentIndex = currentList.indexOfFirst { it.id == currentArticleId }
        if (currentIndex == -1 || currentIndex == 0) return null
        return currentList.getOrNull(currentIndex - 1)
    }

    fun getArticlePosition(currentArticleId: String): ArticlePosition? {
        val currentList = mutableFeedState.value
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
        mutableFeedState.update { currentItems ->
            transform(currentItems)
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

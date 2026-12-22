package com.prof18.feedflow.feedsync.greader.domain

import arrow.fx.coroutines.parZip
import co.touchlab.kermit.Logger
import com.prof18.feedflow.core.domain.DateFormatter
import com.prof18.feedflow.core.domain.FeedSourceLogoRetriever
import com.prof18.feedflow.core.model.CategoryId
import com.prof18.feedflow.core.model.CategoryName
import com.prof18.feedflow.core.model.DataNotFound
import com.prof18.feedflow.core.model.DataResult
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.FeedSourceCategory
import com.prof18.feedflow.core.model.NetworkFailure
import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.core.model.error
import com.prof18.feedflow.core.model.isError
import com.prof18.feedflow.core.model.map
import com.prof18.feedflow.core.model.onSuccessSuspend
import com.prof18.feedflow.core.model.requireSuccess
import com.prof18.feedflow.core.model.success
import com.prof18.feedflow.core.utils.DispatcherProvider
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.feedsync.greader.data.GReaderClient
import com.prof18.feedflow.feedsync.greader.data.dto.ItemContentDTO
import com.prof18.feedflow.feedsync.greader.data.dto.ItemDTO
import com.prof18.feedflow.feedsync.greader.domain.mapping.ItemContentDTOMapper
import com.prof18.feedflow.feedsync.greader.domain.mapping.toFeedSource
import com.prof18.feedflow.feedsync.networkcore.NetworkSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Clock

class GReaderRepository internal constructor(
    private val gReaderClient: GReaderClient,
    private val logger: Logger,
    private val networkSettings: NetworkSettings,
    private val databaseHelper: DatabaseHelper,
    private val itemContentDTOMapper: ItemContentDTOMapper,
    private val dateFormatter: DateFormatter,
    private val dispatcherProvider: DispatcherProvider,
    private val feedSourceLogoRetriever: FeedSourceLogoRetriever,
) {
    // Sign-in, adding a feed and the iOS refresh sync outside the lock of FeedFetcherRepository.
    private val syncMutex = Mutex()

    // Articles the user changed since a sync last applied the server's states. The lists of a running
    // sync can be older than those changes, so it must not overwrite them.
    private val changedItemIds = MutableStateFlow<Set<String>>(emptySet())

    // Listed articles that can't be stored, with the feed that is missing, or null when the article
    // itself is unusable. Kept in memory so they don't take the place of others at every sync.
    private val skippedItems = MutableStateFlow<Map<String, String?>>(emptyMap())

    fun isAccountSet(): Boolean {
        val hasCredentials = networkSettings.getSyncPwd().isNotEmpty() &&
            networkSettings.getSyncUrl().isNotEmpty()
        return when (networkSettings.getSyncAccountType()) {
            SyncAccounts.FRESH_RSS,
            SyncAccounts.MINIFLUX,
            SyncAccounts.BAZQUX,
            -> hasCredentials

            SyncAccounts.DROPBOX,
            SyncAccounts.GOOGLE_DRIVE,
            SyncAccounts.LOCAL,
            SyncAccounts.ICLOUD,
            SyncAccounts.FEEDBIN, null,
            -> false
        }
    }

    suspend fun login(
        username: String,
        password: String,
        baseURL: String,
    ): DataResult<Unit> = gReaderClient.login(username, password, baseURL)
        .map { response ->
            logger.d { "Login successful: $response" }
            val authToken = getAuthToken(response) ?: return NetworkFailure.Unauthorised.error()

            if (authToken == UNAUTHORIZED_MESSAGE) {
                logger.d { "Unauthorized Login" }
                return NetworkFailure.Unauthorised.error()
            }
            syncMutex.withLock {
                networkSettings.setSyncPwd(authToken)
                networkSettings.setSyncUsername(username)
                networkSettings.setSyncUrl(baseURL)
                networkSettings.clearLastSyncDate()
                clearAccountData()
            }
        }

    private suspend fun clearAccountData() {
        changedItemIds.value = emptySet()
        skippedItems.value = emptyMap()
        databaseHelper.deleteAll()
        databaseHelper.clearDeletedFeedItems()
    }

    suspend fun sync(): DataResult<Unit> = syncMutex.withLock {
        withContext(dispatcherProvider.io) { syncAccount() }
    }

    private suspend fun syncAccount(): DataResult<Unit> {
        logger.d { "Sync started" }
        val syncStart = Clock.System.now()

        val categoriesResult = fetchFeedSourcesAndCategories()
        if (categoriesResult.isError()) {
            return categoriesResult
        }

        val previousSync = networkSettings.getLastSyncDate()
        val feedSources = databaseHelper.getFeedSources()

        // The states come first: an article downloaded below brings its own, newer state.
        val (unreadResult, starredResult) = parZip(
            ctx = dispatcherProvider.io,
            { fetchIds(stream = Stream.ReadingList(), excludedStream = Stream.Read()) },
            { fetchIds(stream = Stream.Starred()) },
        ) { unread, starred -> unread to starred }
        if (unreadResult.isError()) {
            return unreadResult.failure.error()
        }
        if (starredResult.isError()) {
            return starredResult.failure.error()
        }
        val unread = unreadResult.requireSuccess()
        val starred = starredResult.requireSuccess()
        applyServerStates(unread = unread, starred = starred)

        val contentResult = if (usesItemIdsSync()) {
            fetchNewContent(since = previousSync, feedSources = feedSources)
        } else {
            downloadMissingItems(
                unread = unread,
                starred = starred,
                feedSources = feedSources,
                previousSync = previousSync,
            )
        }
        if (contentResult.isError()) {
            return contentResult
        }

        // Stamp every source, not only those that returned items, so a source's first real article
        // after this sync is not mistaken for its back-catalog.
        databaseHelper.updateLastSyncTimestamps(
            feedSourceIds = feedSources.map { it.id },
            lastSyncTimestamp = syncStart.toEpochMilliseconds(),
        )
        networkSettings.setLastSyncDate(syncStart.epochSeconds)
        return Unit.success()
    }

    private suspend fun applyServerStates(unread: ItemIds, starred: ItemIds) {
        val changedBeforeRead = changedItemIds.value
        databaseHelper.updateFeedItemReadStatus(
            feedItemIds = unread.ids,
            isComplete = unread.isComplete,
            protectedIds = changedBeforeRead,
        )
        val changedBeforeBookmark = changedItemIds.value
        databaseHelper.updateFeedItemBookmarkStatus(
            feedItemIds = starred.ids,
            isComplete = starred.isComplete,
            protectedIds = changedBeforeBookmark,
        )
        changedItemIds.update { it - changedBeforeRead - changedBeforeBookmark }
    }

    suspend fun updateFavicons() =
        withContext(dispatcherProvider.io) {
            // Singleton: without this the first lookup of a domain answers for the whole process.
            feedSourceLogoRetriever.invalidateLookupCaches()
            gReaderClient.getFeedSourcesAndCategories().onSuccessSuspend { results ->
                val urlMaps = results.subscriptions.map { source ->
                    source.id to feedSourceLogoRetriever.getFeedSourceLogoUrl(source.htmlUrl)
                }
                databaseHelper.updateFeedSourceLogoUrls(urlMaps)
            }
        }

    fun getLastSyncDate(): Long? = networkSettings.getLastSyncDate()

    suspend fun disconnect() {
        // Without credentials a running sync fails at its next request, so the wait below is short.
        networkSettings.deleteAll()
        syncMutex.withLock {
            networkSettings.clearLastSyncDate()
            clearAccountData()
        }
    }

    suspend fun updateBookmarkStatus(feedItemId: FeedItemId, isBookmarked: Boolean): DataResult<Unit> {
        changedItemIds.update { it + feedItemId.id }
        val addTag = if (isBookmarked) Stream.Starred() else null
        val removeTag = if (isBookmarked) null else Stream.Starred()

        val result = gReaderClient.editTag(
            itemIds = formatItemIdsForTagging(listOf(feedItemId)),
            addTag = addTag,
            removeTag = removeTag,
        )
        if (result.isError()) {
            return result
        }

        databaseHelper.updateBookmarkStatus(feedItemId, isBookmarked = isBookmarked)
        // Again: a sync can have dropped the ID while the request was on its way.
        changedItemIds.update { it + feedItemId.id }
        return Unit.success()
    }

    suspend fun updateReadStatus(feedItemIds: List<FeedItemId>, isRead: Boolean): DataResult<Unit> {
        val changedIds = feedItemIds.map { it.id }
        changedItemIds.update { it + changedIds }
        val addTag = if (isRead) Stream.Read() else null
        val removeTag = if (isRead) null else Stream.Read()

        val result = gReaderClient.editTag(
            itemIds = formatItemIdsForTagging(feedItemIds),
            addTag = addTag,
            removeTag = removeTag,
        )
        if (result.isError()) {
            return result
        }

        databaseHelper.updateReadStatus(feedItemIds, isRead = isRead)
        // Again: a sync can have dropped the IDs while the request was on its way.
        changedItemIds.update { it + changedIds }
        return Unit.success()
    }

    suspend fun markAllFeedAsRead(filter: FeedFilter): DataResult<Unit> {
        val feedItemIds = databaseHelper.selectAllUrlsForFilter(filter).map { FeedItemId(it) }
        return updateReadStatus(feedItemIds, isRead = true)
    }

    suspend fun deleteCategory(categoryId: String): DataResult<Unit> {
        val result = gReaderClient.disableTag(categoryId)
        if (result.isError()) {
            return result
        }

        databaseHelper.deleteCategory(categoryId)
        return Unit.success()
    }

    suspend fun deleteFeedSource(feedSourceId: String): DataResult<Unit> {
        val result = gReaderClient.editSubscription(
            feedSourceId = feedSourceId,
            editAction = SubscriptionEditAction.UNSUBSCRIBE,
        )
        if (result.isError()) {
            return result
        }

        databaseHelper.deleteFeedSource(feedSourceId)
        return Unit.success()
    }

    suspend fun fetchFeedSourcesAndCategories(): DataResult<Unit> =
        gReaderClient.getFeedSourcesAndCategories()
            .map { response ->
                val feedSources = response.subscriptions.map { subscription ->
                    subscription.toFeedSource()
                }
                val categories = feedSources.mapNotNull { it.category }

                databaseHelper.insertCategories(categories)
                databaseHelper.insertFeedSource(feedSources)
                databaseHelper.deleteFeedSourceExcept(feedSources.map { it.id })
                databaseHelper.deleteCategoriesExcept(categories.map { it.id })
                Unit.success()
            }

    suspend fun addFeedSource(
        url: String,
        categoryName: FeedSourceCategory?,
        isNotificationEnabled: Boolean,
    ): DataResult<Unit> {
        val result = gReaderClient.addSubscription(url)
        if (result.isError()) {
            return result
        }

        val feedSourceDTO = result.requireSuccess()
        feedSourceDTO.streamId ?: return DataNotFound.error()
        feedSourceDTO.query ?: return DataNotFound.error()

        databaseHelper.updateNotificationEnabledStatus(feedSourceDTO.streamId, isNotificationEnabled)

        val categoryResult = gReaderClient.editSubscription(
            feedSourceId = feedSourceDTO.streamId,
            editAction = SubscriptionEditAction.EDIT,
            addCategoryId = categoryName?.id,
        )
        if (categoryResult.isError()) {
            return categoryResult
        }

        return fetchFeedSourcesAndCategories()
    }

    suspend fun editFeedSource(
        newFeedSource: FeedSource,
        originalFeedSource: FeedSource?,
    ): DataResult<Unit> {
        val categoryUpdate = buildCategoryUpdate(
            originalCategory = originalFeedSource?.category,
            newCategory = newFeedSource.category,
        )
        val result = gReaderClient.editSubscription(
            feedSourceId = newFeedSource.id,
            editAction = SubscriptionEditAction.EDIT,
            title = newFeedSource.title,
            addCategoryId = categoryUpdate.addCategoryId,
            removeCategoryId = categoryUpdate.removeCategoryId,
        )
        if (result.isError()) {
            return result
        }

        databaseHelper.updateFeedSource(newFeedSource)
        fetchFeedSourcesAndCategories()
        return Unit.success()
    }

    suspend fun editFeedSourceName(
        feedSourceId: String,
        newName: String,
    ): DataResult<Unit> {
        val result = gReaderClient.editSubscription(
            feedSourceId = feedSourceId,
            editAction = SubscriptionEditAction.EDIT,
            title = newName,
        )
        if (result.isError()) {
            return result
        }

        databaseHelper.updateFeedSourceName(feedSourceId, newName)
        return Unit.success()
    }

    suspend fun editCategoryName(categoryId: CategoryId, newName: CategoryName): DataResult<Unit> {
        val newCategoryId = buildCategoryId(categoryId, newName)
        val result = gReaderClient.renameTag(
            old = categoryId.value,
            new = newCategoryId,
        )
        if (result.isError()) {
            return result
        }
        databaseHelper.updateCategoryNameAndId(
            oldId = categoryId.value,
            newId = newCategoryId,
            newName = newName.name,
        )
        return Unit.success()
    }

    private suspend fun fetchIds(
        stream: Stream,
        excludedStream: Stream? = null,
    ): DataResult<ItemIds> {
        val ids = mutableListOf<String>()
        var continuation: String? = null
        do {
            val result = gReaderClient.getStreamItemsIDs(
                stream = stream,
                continuation = continuation,
                count = ID_LIST_LIMIT - ids.size,
                excludedStream = excludedStream,
            )
            if (result.isError()) {
                logger.d { "Failed to fetch the IDs of ${stream.id}: $result" }
                return result.failure.error()
            }
            val page = result.requireSuccess()
            page.itemRefs.mapTo(ids) { it.getHexID() }
            continuation = page.continuation
        } while (continuation != null && page.itemRefs.isNotEmpty() && ids.size < ID_LIST_LIMIT)
        return ItemIds(ids = ids, isComplete = continuation == null).success()
    }

    /**
     * Downloads by ID the listed articles the database does not have, newest first. A backlog larger
     * than [MAX_DOWNLOADS_PER_LIST] fills in over the next syncs. Every answer is saved at once, so a
     * failure loses nothing and the next sync continues from there.
     */
    private suspend fun downloadMissingItems(
        unread: ItemIds,
        starred: ItemIds,
        feedSources: List<FeedSource>,
        previousSync: Long?,
    ): DataResult<Unit> {
        val feedSourcesById = feedSources.associateBy { it.id }
        val skippedIds = skippedItems.value
            .filterValues { missingFeedId -> missingFeedId == null || missingFeedId !in feedSourcesById }
            .keys
        val knownIds = databaseHelper.getKnownFeedItemIds(unread.ids)
        // Articles deleted here are included: one that is bookmarked now was bookmarked elsewhere.
        val missingStarredIds = databaseHelper.getMissingFeedItemIds(starred.ids)
        val idsToDownload = unread.ids.filter { it !in knownIds && it !in skippedIds }.take(MAX_DOWNLOADS_PER_LIST) +
            starred.ids.filter { it in missingStarredIds && it !in skippedIds }.take(MAX_DOWNLOADS_PER_LIST)

        for (chunk in idsToDownload.distinct().chunked(ITEM_CONTENTS_CHUNK_SIZE)) {
            val contentResult = gReaderClient.getItemContents(chunk)
            if (contentResult.isError()) {
                logger.d { "Failed to download missing articles: $contentResult" }
                return contentResult.failure.error()
            }
            saveDownloadedItems(
                requestedIds = chunk,
                items = contentResult.requireSuccess().items,
                feedSourcesById = feedSourcesById,
                previousSync = previousSync,
            )
        }
        return Unit.success()
    }

    private suspend fun saveDownloadedItems(
        requestedIds: List<String>,
        items: List<ItemContentDTO>,
        feedSourcesById: Map<String, FeedSource>,
        previousSync: Long?,
    ) {
        val skipped = mutableMapOf<String, String?>()
        val oldItemIds = mutableListOf<String>()
        val feedItems = items.mapNotNull { item ->
            val feedSource = feedSourcesById[item.origin.streamId]
            val feedItem = feedSource?.let {
                itemContentDTOMapper.mapToFeedItem(itemContentDTO = item, feedSource = it)
            }
            if (feedItem == null) {
                skipped[item.hexID] = item.origin.streamId.takeIf { feedSource == null }
            } else if (item.isOlderThan(previousSync)) {
                oldItemIds.add(feedItem.id)
            }
            feedItem
        }
        // An answer without any article is not trusted: FreshRSS sends one when its database fails.
        if (items.isNotEmpty()) {
            val returnedIds = items.mapTo(mutableSetOf()) { it.hexID }
            requestedIds.filter { it !in returnedIds }.associateWithTo(skipped) { null }
        }
        skippedItems.update { it + skipped }
        databaseHelper.insertFeedItems(
            feedItems = feedItems,
            // Written when every download succeeded: until then the feed still counts as never synced.
            lastSyncTimestamp = null,
            markFirstSyncItemsAsNotified = true,
            alreadyNotifiedItemIds = oldItemIds,
        )
    }

    /**
     * Articles the server had before the last sync are back-catalog and must not be announced. The
     * margin covers servers that publish an article some minutes after fetching it, and clock drift.
     */
    private fun ItemContentDTO.isOlderThan(previousSync: Long?): Boolean {
        val arrivedAtMillis = crawlTimeMsec?.toLongOrNull() ?: (published * MILLIS_IN_SECOND)
        return previousSync == null ||
            arrivedAtMillis < (previousSync - NOTIFICATION_MARGIN_SECONDS) * MILLIS_IN_SECOND
    }

    private suspend fun fetchNewContent(since: Long?, feedSources: List<FeedSource>): DataResult<Unit> {
        val unreadResult = fetchContentWithItemIds(
            stream = Stream.ReadingList(),
            excludedStream = Stream.Read(),
            since = since,
            feedSources = feedSources,
        )
        if (unreadResult.isError()) {
            return unreadResult
        }
        return fetchContentWithItemIds(stream = Stream.Starred(), since = since, feedSources = feedSources)
    }

    private suspend fun fetchContentWithItemIds(
        stream: Stream,
        excludedStream: Stream? = null,
        since: Long?,
        feedSources: List<FeedSource>,
    ): DataResult<Unit> {
        var idsResult = fetchItemIds(stream = stream, excludedStream = excludedStream, since = since)
        if (idsResult.isError()) {
            logger.d { "Failed to fetch item IDs: $idsResult" }
            return idsResult.failure.error()
        }

        var itemIds = idsResult.requireSuccess().map { item ->
            if (isBazquxAccount()) {
                item.id
            } else {
                item.getHexID()
            }
        }
        if (itemIds.isEmpty() && since != null && !databaseHelper.hasFeedItems()) {
            logger.d { "No items with since filter and empty DB; retrying without since" }
            idsResult = fetchItemIds(stream = stream, excludedStream = excludedStream, since = null)
            if (idsResult.isError()) {
                logger.d { "Failed to fetch item IDs without since: $idsResult" }
                return idsResult.failure.error()
            }
            itemIds = idsResult.requireSuccess().map { item ->
                if (isBazquxAccount()) {
                    item.id
                } else {
                    item.getHexID()
                }
            }
        }
        if (itemIds.isEmpty()) {
            return Unit.success()
        }

        val itemsToSave = mutableListOf<ItemContentDTO>()
        for (chunk in itemIds.chunked(ITEM_CONTENTS_CHUNK_SIZE)) {
            val contentResult = gReaderClient.getItemContents(chunk)
            if (contentResult.isError()) {
                logger.d { "Failed to fetch item contents: $contentResult" }
                return contentResult.failure.error()
            }
            contentResult.onSuccessSuspend { items ->
                itemsToSave.addAll(items.items)
            }
        }

        val feedItems = itemsToSave.mapNotNull { item ->
            val feedSource = feedSources.firstOrNull {
                it.id == item.origin.streamId
            } ?: return@mapNotNull null
            itemContentDTOMapper.mapToFeedItem(
                itemContentDTO = item,
                feedSource = feedSource,
            )
        }
        databaseHelper.insertFeedItems(
            feedItems = feedItems,
            lastSyncTimestamp = dateFormatter.currentTimeMillis(),
            markFirstSyncItemsAsNotified = true,
        )

        return Unit.success()
    }

    private suspend fun fetchItemIds(
        stream: Stream,
        excludedStream: Stream?,
        since: Long?,
    ): DataResult<List<ItemDTO>> {
        var continuation: String? = null
        var page = 0
        val items = mutableListOf<ItemDTO>()

        do {
            val result = gReaderClient.getStreamItemsIDs(
                stream = stream,
                since = since,
                continuation = continuation,
                count = PAGE_SIZE,
                excludedStream = excludedStream,
            )

            if (result.isError()) {
                return result.failure.error()
            }

            result.onSuccessSuspend { response ->
                items.addAll(response.itemRefs)
                continuation = response.continuation
                page++
            }
        } while (continuation != null && page < MAX_PAGES)

        return items.success()
    }

    private fun getAuthToken(responseBody: String): String? =
        responseBody
            .split("\n")
            .map { it.split("=") }
            .associate {
                it.first() to it.last()
            }
            .getOrElse("Auth") { null }

    private fun usesItemIdsSync(): Boolean =
        networkSettings.getSyncAccountType() == SyncAccounts.MINIFLUX ||
            networkSettings.getSyncAccountType() == SyncAccounts.BAZQUX

    private fun isBazquxAccount(): Boolean =
        networkSettings.getSyncAccountType() == SyncAccounts.BAZQUX

    private fun formatItemIdsForTagging(feedItemIds: List<FeedItemId>): List<String> {
        if (!isBazquxAccount()) {
            return feedItemIds.map { it.id }
        }

        return feedItemIds.map { feedItemId ->
            val id = feedItemId.id
            if (id.startsWith(BAZQUX_ITEM_ID_PREFIX)) {
                id
            } else {
                "$BAZQUX_ITEM_ID_PREFIX$id"
            }
        }
    }

    fun buildCategoryId(categoryName: CategoryName): String =
        "user/-/label/${categoryName.name}"

    private fun buildCategoryId(categoryId: CategoryId, newName: CategoryName): String {
        val existingPrefix = categoryId.value.substringBefore("/label/")
        val userPrefix = if (categoryId.value.contains("/label/")) {
            existingPrefix
        } else {
            "user/-"
        }
        return "$userPrefix/label/${newName.name}"
    }

    private data class ItemIds(val ids: List<String>, val isComplete: Boolean)

    companion object {
        private const val UNAUTHORIZED_MESSAGE = "Unauthorized"
        private const val ID_LIST_LIMIT = 10_000
        private const val MAX_DOWNLOADS_PER_LIST = 1_000
        private const val NOTIFICATION_MARGIN_SECONDS = 600
        private const val PAGE_SIZE = 500
        private const val MAX_PAGES = 2
        private const val ITEM_CONTENTS_CHUNK_SIZE = 100
        private const val MILLIS_IN_SECOND = 1000
        private const val BAZQUX_ITEM_ID_PREFIX = "tag:google.com,2005:reader/item/"
    }
}

internal fun buildCategoryUpdate(
    originalCategory: FeedSourceCategory?,
    newCategory: FeedSourceCategory?,
): CategoryUpdate {
    val originalCategoryId = originalCategory?.id
    val newCategoryId = newCategory?.id
    if (originalCategoryId == newCategoryId) {
        return CategoryUpdate()
    }

    return CategoryUpdate(
        addCategoryId = newCategoryId,
        removeCategoryId = originalCategoryId,
    )
}

internal data class CategoryUpdate(
    val addCategoryId: String? = null,
    val removeCategoryId: String? = null,
)

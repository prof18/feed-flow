package com.prof18.feedflow.database

import app.cash.sqldelight.EnumColumnAdapter
import app.cash.sqldelight.Transacter
import app.cash.sqldelight.TransactionWithReturn
import app.cash.sqldelight.adapter.primitive.IntColumnAdapter
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOneOrDefault
import app.cash.sqldelight.coroutines.mapToOneOrNull
import app.cash.sqldelight.db.SqlDriver
import co.touchlab.kermit.Logger
import com.prof18.feedflow.core.model.ArticleExportFilter
import com.prof18.feedflow.core.model.ArticleNotificationPolicy
import com.prof18.feedflow.core.model.ArticleOpenMode
import com.prof18.feedflow.core.model.ArticleToNotify
import com.prof18.feedflow.core.model.AudioEnclosure
import com.prof18.feedflow.core.model.CategoryWithUnreadCount
import com.prof18.feedflow.core.model.CloudFeedAndCategorySnapshot
import com.prof18.feedflow.core.model.CloudFeedOrCategoryEntity
import com.prof18.feedflow.core.model.CloudFeedOrCategoryField
import com.prof18.feedflow.core.model.CloudPendingFeedOrCategoryChange
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedItem
import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.model.FeedItemImportData
import com.prof18.feedflow.core.model.FeedItemToPrefetch
import com.prof18.feedflow.core.model.FeedItemUrlInfo
import com.prof18.feedflow.core.model.FeedOrder
import com.prof18.feedflow.core.model.FeedRecoveryProfile
import com.prof18.feedflow.core.model.FeedRecoveryRecord
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.FeedSourceCacheInfo
import com.prof18.feedflow.core.model.FeedSourceCategory
import com.prof18.feedflow.core.model.FeedSourceToNotify
import com.prof18.feedflow.core.model.FeedSourceWithUnreadCount
import com.prof18.feedflow.core.model.ParsedFeedSource
import com.prof18.feedflow.core.model.PrefetchQueueItem
import com.prof18.feedflow.core.model.RecoveredFeedOperation
import com.prof18.feedflow.core.model.SyncedFeedItem
import com.prof18.feedflow.core.model.WidgetContentFilter
import com.prof18.feedflow.core.model.applyCloudFeedAndCategoryChanges
import com.prof18.feedflow.core.utils.LiveQueryGate
import com.prof18.feedflow.core.utils.withSuspensionGuard
import com.prof18.feedflow.db.Cloud_pending_article_flag
import com.prof18.feedflow.db.Cloud_pending_feed_or_category_change
import com.prof18.feedflow.db.FeedFlowDB
import com.prof18.feedflow.db.Feed_item_status
import com.prof18.feedflow.db.Feed_recovery_profile
import com.prof18.feedflow.db.Feed_recovery_record
import com.prof18.feedflow.db.Feed_source
import com.prof18.feedflow.db.Feed_source_cache_info
import com.prof18.feedflow.db.Feed_source_category
import com.prof18.feedflow.db.Feed_source_preferences
import com.prof18.feedflow.db.GetFeedSourcesWithUnreadCount
import com.prof18.feedflow.db.Read_status_pending_action
import com.prof18.feedflow.db.Search
import com.prof18.feedflow.db.SelectFeedSourceById
import com.prof18.feedflow.db.SelectFeedUrls
import com.prof18.feedflow.db.SelectFeeds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

class DatabaseHelper(
    private val sqlDriver: SqlDriver,
    private val backgroundDispatcher: CoroutineDispatcher,
    private val logger: Logger,
    private val liveQueryGate: LiveQueryGate,
) {
    private val dbRef: FeedFlowDB = FeedFlowDB(
        sqlDriver,
        cloud_pending_article_flagAdapter = Cloud_pending_article_flag.Adapter(
            field_Adapter = EnumColumnAdapter(),
        ),
        cloud_pending_feed_or_category_changeAdapter = Cloud_pending_feed_or_category_change.Adapter(
            entityAdapter = EnumColumnAdapter(),
            field_Adapter = EnumColumnAdapter(),
        ),
        feed_recovery_recordAdapter = Feed_recovery_record.Adapter(
            modeAdapter = EnumColumnAdapter(),
        ),
        feed_source_cache_infoAdapter = Feed_source_cache_info.Adapter(
            user_agent_tierAdapter = EnumColumnAdapter(),
        ),
        feed_sourceAdapter = Feed_source.Adapter(
            positionAdapter = IntColumnAdapter,
        ),
        feed_source_preferencesAdapter = Feed_source_preferences.Adapter(
            article_open_modeAdapter = EnumColumnAdapter(),
            pinned_positionAdapter = IntColumnAdapter,
        ),
        feed_source_categoryAdapter = Feed_source_category.Adapter(
            positionAdapter = IntColumnAdapter,
        ),
        feed_item_statusAdapter = Feed_item_status.Adapter(
            typeAdapter = EnumColumnAdapter(),
        ),
    )

    fun close() {
        sqlDriver.close()
    }

    private fun <T> Flow<T>.pausedInBackground(): Flow<T> = liveQueryGate.whileOpen(this)

    suspend fun getFeedSources(): List<FeedSource> = withContext(backgroundDispatcher) {
        dbRef.feedSourceQueries
            .selectFeedUrls()
            .executeAsList()
            .map(::transformToFeedSource)
    }

    suspend fun getPinnedFeedSourceIds(): List<String> = withContext(backgroundDispatcher) {
        dbRef.feedSourcePreferencesQueries
            .getPinnedFeedSourceIds()
            .executeAsList()
    }

    suspend fun getFeedSource(feedSourceId: String): FeedSource? =
        withContext(backgroundDispatcher) {
            dbRef.feedSourceQueries
                .selectFeedSourceById(feedSourceId)
                .executeAsOneOrNull()
                ?.let { feedSource ->
                    transformToFeedSource(feedSource)
                }
        }

    fun getFeedSourcesFlow(): Flow<List<FeedSource>> =
        dbRef.feedSourceQueries
            .selectFeedUrls()
            .asFlow()
            .catch {
                logger.d(it) { "Something wrong while getting data from Database" }
            }
            .mapToList(backgroundDispatcher)
            .pausedInBackground()
            .map { feedSources ->
                feedSources.map(::transformToFeedSource)
            }
            .flowOn(backgroundDispatcher)

    fun getFeedSourcesWithUnreadCountFlow(): Flow<List<FeedSourceWithUnreadCount>> =
        dbRef.viewQueries
            .getFeedSourcesWithUnreadCount()
            .asFlow()
            .catch {
                logger.d(it) { "Something wrong while getting data from Database" }
            }
            .mapToList(backgroundDispatcher)
            .pausedInBackground()
            .map { feedSources -> feedSources.map(::transformToFeedSourceWithUnreadCount) }
            .flowOn(backgroundDispatcher)

    suspend fun getFeedSourcesWithUnreadCount(): List<FeedSourceWithUnreadCount> =
        withContext(backgroundDispatcher) {
            dbRef.viewQueries.getFeedSourcesWithUnreadCount()
                .executeAsList()
                .map(::transformToFeedSourceWithUnreadCount)
        }

    /**
     * Emits once on subscription and after every write to the articles. The query itself never
     * runs: the flow only signals that something changed.
     */
    fun getFeedItemChangesFlow(): Flow<Unit> =
        dbRef.feedItemQueries.countFeedItems()
            .asFlow()
            .map { }
            .pausedInBackground()

    private fun transformToFeedSourceWithUnreadCount(source: GetFeedSourcesWithUnreadCount) =
        FeedSourceWithUnreadCount(
            feedSource = transformToFeedSourceWithCount(source),
            unreadCount = source.unread_count,
        )

    suspend fun getFeedItems(
        feedFilter: FeedFilter,
        pageSize: Long,
        showReadItems: Boolean,
        sortOrder: FeedOrder,
        lastPubDate: Long? = null,
        lastUrlHash: String? = null,
    ): List<SelectFeeds> = withContext(backgroundDispatcher) {
        dbRef.feedItemQueries
            .selectFeeds(
                sortOrder = sortOrder.sqlValue,
                feedSourceId = feedFilter.getFeedSourceId(),
                feedSourceCategoryId = feedFilter.getCategoryId(),
                isRead = feedFilter.getIsReadFlag(showReadItems),
                isBookmarked = feedFilter.getBookmarkFlag(),
                isUncategorized = feedFilter.getIsUncategorized(),
                isHidden = feedFilter.getIsHiddenFromTimelineFlag(),
                lastUrlHash = lastUrlHash,
                lastPubDate = lastPubDate,
                pageSize = pageSize,
            )
            .executeAsList()
    }

    fun getFeedWidgetItems(
        pageSize: Long,
        filter: WidgetContentFilter = WidgetContentFilter.Timeline,
    ): Flow<List<SelectFeeds>> =
        dbRef.feedItemQueries
            .selectFeeds(
                sortOrder = "DESC", // Default for widget, or make it configurable if needed
                feedSourceId = (filter as? WidgetContentFilter.Source)?.feedSourceId,
                feedSourceCategoryId = (filter as? WidgetContentFilter.Category)?.categoryId,
                isRead = if (filter is WidgetContentFilter.Bookmarks) null else false,
                isBookmarked = if (filter is WidgetContentFilter.Bookmarks) true else null,
                isUncategorized = null,
                isHidden = if (filter is WidgetContentFilter.Timeline) 0 else null,
                lastUrlHash = null,
                lastPubDate = null,
                pageSize = pageSize,
            )
            .asFlow()
            .mapToList(backgroundDispatcher)
            .pausedInBackground()

    suspend fun insertCategories(
        categories: List<FeedSourceCategory>,
        cloudSessionId: String? = null,
        withCurrentSession: (() -> Unit) -> Unit = { it() },
    ) = cloudMutation(withCurrentSession) {
        categories.forEach { category ->
            upsertCategory(category, cloudSessionId)
        }
    }

    suspend fun insertFeedSource(
        feedSource: List<ParsedFeedSource>,
        cloudSessionId: String? = null,
        withCurrentSession: (() -> Unit) -> Unit = { it() },
    ) = cloudMutation(withCurrentSession) {
        feedSource.forEach { writeFeedSource(it, cloudSessionId) }
        dbRef.feedRecoveryQueries.deleteStaleRecords()
    }

    private fun writeFeedSource(feedSource: ParsedFeedSource, cloudSessionId: String?) {
        feedSource.category?.let { category ->
            insertEmbeddedCategoryIfNeeded(category, cloudSessionId)
        }
        val existing = dbRef.feedSourceQueries.selectCloudFieldsById(feedSource.id).executeAsOneOrNull()
        if (feedSource.websiteUrl != null) {
            dbRef.feedSourceQueries.insertFeedSourceWithWebsite(
                url_hash = feedSource.id,
                url = feedSource.url,
                title = feedSource.title,
                category_id = feedSource.category?.id,
                logo_url = feedSource.logoUrl,
                website_url = feedSource.websiteUrl,
            )
        } else {
            dbRef.feedSourceQueries.insertFeedSource(
                url_hash = feedSource.id,
                url = feedSource.url,
                title = feedSource.title,
                category_id = feedSource.category?.id,
                logo_url = feedSource.logoUrl,
            )
        }
        dbRef.feedSourceQueries.updateFeedSourceMetadata(
            urlHash = feedSource.id,
            url = feedSource.url,
            title = feedSource.title,
            categoryId = feedSource.category?.id,
            logoUrl = feedSource.logoUrl,
            websiteUrl = feedSource.websiteUrl,
        )
        val inserted = dbRef.feedSourceQueries.selectCloudFieldsById(feedSource.id).executeAsOneOrNull()
        if (existing == null && inserted != null) {
            recordCloudFeedOrCategoryCreation(
                sessionId = cloudSessionId,
                entity = CloudFeedOrCategoryEntity.SOURCE,
                id = feedSource.id,
                fields = listOf(
                    CloudFeedOrCategoryField.URL to inserted.url,
                    CloudFeedOrCategoryField.TITLE to inserted.title,
                    CloudFeedOrCategoryField.CATEGORY to inserted.category_id,
                    CloudFeedOrCategoryField.LOGO to inserted.logo_url,
                ),
            )
        } else if (existing != null && inserted != null) {
            recordCloudFeedOrCategoryUpdates(
                sessionId = cloudSessionId,
                entity = CloudFeedOrCategoryEntity.SOURCE,
                id = feedSource.id,
                fields = buildList {
                    if (existing.url != inserted.url) add(CloudFeedOrCategoryField.URL to inserted.url)
                    if (existing.title != inserted.title) {
                        add(CloudFeedOrCategoryField.TITLE to inserted.title)
                    }
                    if (existing.category_id != inserted.category_id) {
                        add(CloudFeedOrCategoryField.CATEGORY to inserted.category_id)
                    }
                    if (existing.logo_url != inserted.logo_url) {
                        add(CloudFeedOrCategoryField.LOGO to inserted.logo_url)
                    }
                },
            )
        }
    }

    suspend fun insertFeedItems(
        feedItems: List<FeedItem>,
        lastSyncTimestamp: Long?,
        markFirstSyncItemsAsNotified: Boolean = false,
        alreadyNotifiedItemIds: List<String> = emptyList(),
    ) =
        dbRef.transactionWithContext(backgroundDispatcher, suspensionGuardReason = "Saving fetched articles") {
            writeFetchedItems(feedItems, lastSyncTimestamp, markFirstSyncItemsAsNotified)
            alreadyNotifiedItemIds.chunked(ArticleNotificationPolicy.ACK_CHUNK_SIZE).forEach { chunk ->
                dbRef.feedItemQueries.markArticleItemsNotified(chunk)
            }
        }

    /**
     * Saves everything one refresh produced in a single transaction, so a failure never leaves new
     * timestamps or cache validators next to articles that were not saved (or the other way around).
     */
    suspend fun persistFeedRefresh(
        feedItems: List<FeedItem>,
        syncedFeedSourceIds: List<String>,
        lastSyncTimestamp: Long,
        updatedCacheInfo: List<FeedSourceCacheInfo>,
        markFirstSyncItemsAsNotified: Boolean,
    ) = dbRef.transactionWithContext(backgroundDispatcher, suspensionGuardReason = "Saving fetched articles") {
        if (feedItems.isNotEmpty()) {
            writeFetchedItems(feedItems, lastSyncTimestamp, markFirstSyncItemsAsNotified)
        }
        for (feedSourceId in syncedFeedSourceIds) {
            dbRef.feedSourceQueries.updateLastSyncTimestamp(lastSyncTimestamp, feedSourceId)
        }
        updatedCacheInfo.forEach(::writeCacheInfo)
    }

    private fun writeFetchedItems(
        feedItems: List<FeedItem>,
        lastSyncTimestamp: Long?,
        markFirstSyncItemsAsNotified: Boolean,
    ) {
        writeFeedItems(feedItems)

        // A source's first sync brings in its back-catalog, which must not be announced as new.
        if (markFirstSyncItemsAsNotified) {
            feedItems
                .filter { it.feedSource.lastSyncTimestamp == null }
                .mapTo(mutableSetOf()) { it.feedSource.id }
                .forEach { feedSourceId ->
                    dbRef.feedItemQueries.markFeedSourceItemsNotified(feedSourceId)
                }
        }

        if (lastSyncTimestamp == null) return

        // One update per source instead of one per item: the timestamp is identical for all
        // of them, and this transaction is on the path that gets killed for running long.
        for (feedSourceId in feedItems.mapTo(mutableSetOf()) { it.feedSource.id }) {
            dbRef.feedSourceQueries.updateLastSyncTimestamp(lastSyncTimestamp, feedSourceId)
        }
    }

    private fun writeFeedItems(feedItems: List<FeedItem>) {
        for (feedItem in feedItems) {
            with(feedItem) {
                // Bookmarked articles are never deleted, so one that is bookmarked now must come back.
                val isDeleted = !isBookmarked && dbRef.deletedFeedItemsQueries.isItemDeleted(id).executeAsOne()
                if (isDeleted) return@with

                val validatedAudioUrl = AudioEnclosure.validatedUrl(audioUrl)
                dbRef.feedItemQueries.insertFeedItem(
                    url_hash = id,
                    url = url,
                    title = title,
                    subtitle = subtitle,
                    content = content,
                    image_url = imageUrl,
                    feed_source_id = feedSource.id,
                    pub_date = pubDateMillis,
                    comments_url = commentsUrl,
                    audio_url = validatedAudioUrl,
                    is_read = isRead,
                    is_bookmarked = isBookmarked,
                    notification_sent = isRead,
                )
                // INSERT OR IGNORE leaves existing items untouched; enrich or rotate their audio URL.
                validatedAudioUrl?.let {
                    dbRef.feedItemQueries.updateFeedItemAudioUrl(
                        audioUrl = validatedAudioUrl,
                        urlHash = id,
                        feedSourceId = feedSource.id,
                    )
                }
            }
        }
    }

    suspend fun hasFeedItems(): Boolean = withContext(backgroundDispatcher) {
        dbRef.feedItemQueries.countFeedItems().executeAsOne() > 0
    }

    suspend fun getFeedItemContent(urlHash: String): String? = withContext(backgroundDispatcher) {
        dbRef.feedItemQueries.selectFeedItemContent(urlHash).executeAsOneOrNull()?.content
    }

    suspend fun getFeedItemAudioUrl(feedId: String): String? = withContext(backgroundDispatcher) {
        AudioEnclosure.validatedUrl(
            dbRef.feedItemQueries.selectFeedItemAudioUrl(feedId).executeAsOneOrNull()?.audio_url,
        )
    }

    suspend fun getFeedItemAudioArtwork(feedId: String): String? = withContext(backgroundDispatcher) {
        val artwork = dbRef.feedItemQueries.selectFeedItemAudioArtwork(feedId).executeAsOneOrNull()
        AudioEnclosure.validatedUrl(artwork?.image_url) ?: AudioEnclosure.validatedUrl(artwork?.logo_url)
    }

    suspend fun getMissingFeedItemIds(feedItemIds: List<String>): Set<String> =
        dbRef.transactionWithContext(backgroundDispatcher, suspensionGuardReason = "Finding missing articles") {
            withFeedItemIdsForChecks(feedItemIds) {
                dbRef.feedItemTempQueries.selectMissingFeedItemIds().executeAsList().toSet()
            }
        }

    /** Must run inside a transaction: the ids table is shared. */
    private fun <T> withFeedItemIdsForChecks(feedItemIds: Collection<String>, block: () -> T): T {
        dbRef.feedItemTempQueries.clearTempFeedItemIds()
        feedItemIds.forEach { feedItemId ->
            dbRef.feedItemTempQueries.insertTempFeedItemId(feedItemId)
        }
        val result = block()
        dbRef.feedItemTempQueries.clearTempFeedItemIds()
        return result
    }

    suspend fun markAsRead(itemsToUpdates: List<FeedItemId>) =
        dbRef.transactionWithContext(backgroundDispatcher) {
            for (item in itemsToUpdates) {
                dbRef.feedItemQueries.updateReadStatus(urlHash = item.id, isRead = true)
            }
        }

    suspend fun updateReadStatus(
        feedItemId: FeedItemId,
        isRead: Boolean,
        cloudSessionId: String? = null,
        withCurrentSession: (() -> Unit) -> Unit = { it() },
    ) = cloudMutation(withCurrentSession) {
        dbRef.feedItemQueries.updateReadStatus(urlHash = feedItemId.id, isRead = isRead)
        recordCloudPendingArticleFlags(cloudSessionId, listOf(feedItemId.id), CloudArticleFlag.READ, isRead)
    }

    suspend fun updateReadStatus(
        feedItemId: List<FeedItemId>,
        isRead: Boolean,
        cloudSessionId: String? = null,
        withCurrentSession: (() -> Unit) -> Unit = { it() },
    ) = cloudMutation(withCurrentSession, suspensionGuardReason = "Updating read status") {
        feedItemId.chunked(SQL_BATCH_SIZE).forEach { batch ->
            dbRef.feedItemQueries.updateAllReadStatus(urlHash = batch.map { it.id }, isRead = isRead)
        }
        recordCloudPendingArticleFlags(cloudSessionId, feedItemId.map { it.id }, CloudArticleFlag.READ, isRead)
    }

    suspend fun ensureCloudSyncState(sessionId: String) {
        dbRef.transactionWithContext(backgroundDispatcher) {
            dbRef.cloudPendingArticleFlagQueries.insertCloudSyncState(sessionId)
        }
    }

    suspend fun getCloudPendingArticleFlags(sessionId: String): List<CloudPendingArticleFlag> =
        withContext(backgroundDispatcher) {
            val queries = dbRef.cloudPendingArticleFlagQueries
            queries.selectCloudPendingArticleFlags(sessionId) { itemId, field, value, revision ->
                CloudPendingArticleFlag(
                    itemId = itemId,
                    field = field,
                    value = value,
                    revision = revision,
                )
            }.executeAsList()
        }

    fun observeCloudPendingArticleFlags(sessionId: String): Flow<Boolean> =
        dbRef.cloudPendingArticleFlagQueries.countCloudPendingArticleFlags(sessionId).asFlow()
            .mapToOneOrDefault(0L, backgroundDispatcher)
            .pausedInBackground()
            .map { it > 0 }

    suspend fun getCloudPendingFeedAndCategoryChanges(sessionId: String): List<CloudPendingFeedOrCategoryChange> =
        withContext(backgroundDispatcher) {
            selectCloudPendingFeedAndCategoryChanges(sessionId)
        }

    fun observeCloudPendingFeedAndCategoryChanges(sessionId: String): Flow<Boolean> =
        dbRef.cloudPendingFeedOrCategoryChangeQueries.countCloudPendingFeedAndCategoryChanges(sessionId).asFlow()
            .mapToOneOrDefault(0L, backgroundDispatcher)
            .pausedInBackground()
            .map { it > 0 }

    suspend fun acknowledgeCloudPendingFeedAndCategoryChanges(
        sessionId: String,
        captured: List<CloudPendingFeedOrCategoryChange>,
    ) = dbRef.transactionWithContext(backgroundDispatcher) {
        captured.forEach { change ->
            dbRef.cloudPendingFeedOrCategoryChangeQueries.deleteCloudPendingFeedOrCategoryChangeIfRevisionMatches(
                sessionId = sessionId,
                entity = change.entity,
                id = change.id,
                field = change.field,
                revision = change.revision,
            )
        }
    }

    suspend fun acknowledgeCloudPendingArticleFlags(
        sessionId: String,
        captured: List<CloudPendingArticleFlag>,
    ) = dbRef.transactionWithContext(backgroundDispatcher) {
        captured.forEach { pendingField ->
            dbRef.cloudPendingArticleFlagQueries.deleteCloudPendingArticleFlagIfRevisionMatches(
                sessionId = sessionId,
                itemId = pendingField.itemId,
                field = pendingField.field,
                revision = pendingField.revision,
            )
        }
    }

    suspend fun applyCloudFeedAndCategoryChanges(
        snapshot: CloudFeedAndCategorySnapshot,
        sessionId: String,
        withCurrentSession: (() -> Unit) -> Unit = { it() },
    ) = dbRef.transactionWithContext(backgroundDispatcher, suspensionGuardReason = "Applying cloud feed changes") {
        val merged = snapshot.applyCloudFeedAndCategoryChanges(selectCloudPendingFeedAndCategoryChanges(sessionId))
        withCurrentSession {
            reconcileCategories(merged.categories)
            reconcileSources(merged.sources)
        }
        dbRef.feedRecoveryQueries.deleteStaleRecords()
    }

    private fun reconcileCategories(categories: List<FeedSourceCategory>) {
        val positions = dbRef.feedSourceCategoryQueries.selectAll().executeAsList().associate { it.id to it.position }
        // Reinsert together so valid remote title swaps cannot collide with the old unique titles.
        dbRef.feedSourceCategoryQueries.deleteAll()
        categories.forEach { category ->
            dbRef.feedSourceCategoryQueries.insertFeedSourceCategory(
                id = category.id,
                title = category.title,
            )
            dbRef.feedSourceCategoryQueries.updateCategoryPosition(
                id = category.id,
                position = positions[category.id] ?: category.position,
            )
        }
    }

    private fun reconcileSources(sources: List<ParsedFeedSource>) {
        deleteFeedSourcesNotIn(sources.map { it.id })
        sources.forEach { source ->
            val existing = dbRef.feedSourceQueries.selectCloudFieldsById(source.id).executeAsOneOrNull()
            if (existing != null && existing.url != source.url) {
                dbRef.feedSourceCacheInfoQueries.deleteCacheInfo(source.id)
            }
            val websiteUrl = source.websiteUrl ?: existing?.website_url
            if (websiteUrl != null) {
                dbRef.feedSourceQueries.insertFeedSourceWithWebsite(
                    url_hash = source.id,
                    url = source.url,
                    title = source.title,
                    category_id = source.category?.id,
                    logo_url = source.logoUrl,
                    website_url = websiteUrl,
                )
            } else {
                dbRef.feedSourceQueries.insertFeedSource(
                    url_hash = source.id,
                    url = source.url,
                    title = source.title,
                    category_id = source.category?.id,
                    logo_url = source.logoUrl,
                )
            }
            dbRef.feedSourceQueries.updateFeedSourceMetadata(
                urlHash = source.id,
                url = source.url,
                title = source.title,
                categoryId = source.category?.id,
                logoUrl = source.logoUrl,
                websiteUrl = websiteUrl,
            )
        }
    }

    suspend fun upsertReadStatusPendingActions(
        feedItemIds: List<FeedItemId>,
        isRead: Boolean,
        syncAccount: String,
    ) = dbRef.transactionWithContext(backgroundDispatcher, suspensionGuardReason = "Saving pending read status") {
        feedItemIds.forEach { feedItemId ->
            dbRef.readStatusPendingActionQueries.upsertReadStatusPendingAction(
                feed_item_id = feedItemId.id,
                sync_account = syncAccount,
                is_read = isRead,
            )
        }
    }

    suspend fun getReadStatusPendingActions(syncAccount: String): List<Read_status_pending_action> =
        withContext(backgroundDispatcher) {
            dbRef.readStatusPendingActionQueries
                .selectReadStatusPendingActions(syncAccount)
                .executeAsList()
        }

    suspend fun deleteReadStatusPendingActions(
        feedItemIds: List<FeedItemId>,
        isRead: Boolean,
        syncAccount: String,
    ) = dbRef.transactionWithContext(backgroundDispatcher) {
        feedItemIds.chunked(SQL_BATCH_SIZE).forEach { batch ->
            dbRef.readStatusPendingActionQueries.deleteReadStatusPendingActions(
                syncAccount = syncAccount,
                isRead = isRead,
                feedItemIds = batch.map { it.id },
            )
        }
    }

    suspend fun deleteAllReadStatusPendingActions() =
        dbRef.transactionWithContext(backgroundDispatcher) {
            dbRef.readStatusPendingActionQueries.deleteAllReadStatusPendingActions()
        }

    suspend fun countReadStatusPendingActions(): Long =
        withContext(backgroundDispatcher) {
            dbRef.readStatusPendingActionQueries.countReadStatusPendingActions().executeAsOne()
        }

    suspend fun markAllFeedAsRead(
        feedFilter: FeedFilter,
        cloudSessionId: String? = null,
        withCurrentSession: (() -> Unit) -> Unit = { it() },
    ) = cloudMutation(withCurrentSession, suspensionGuardReason = "Marking articles as read") {
        val affectedItemIds = when {
            cloudSessionId == null -> emptyList()
            feedFilter == FeedFilter.Read -> emptyList()
            else -> {
                dbRef.feedItemQueries.selectFeedUrlsForFilter(
                    feedSourceId = feedFilter.getFeedSourceId(),
                    feedSourceCategoryId = feedFilter.getCategoryId(),
                    isRead = false,
                    isBookmarked = feedFilter.getBookmarkFlag(),
                    isUncategorized = feedFilter.getIsUncategorized(),
                    isHidden = null,
                ).executeAsList()
            }
        }
        when (feedFilter) {
            is FeedFilter.Category -> {
                dbRef.feedItemQueries.markAllReadByCategory(feedFilter.feedCategory.id)
            }

            is FeedFilter.Source -> {
                dbRef.feedItemQueries.markAllReadByFeedSource(feedFilter.feedSource.id)
            }

            FeedFilter.Timeline -> {
                dbRef.feedItemQueries.markAllRead()
            }

            FeedFilter.Uncategorized -> {
                dbRef.feedItemQueries.markAllReadUncategorized()
            }

            FeedFilter.Bookmarks -> {
                dbRef.feedItemQueries.markAllReadBookmarked()
            }

            FeedFilter.Read -> {
                // Do nothing
            }
        }
        recordCloudPendingArticleFlags(cloudSessionId, affectedItemIds, CloudArticleFlag.READ, true)
    }

    suspend fun getNewerItems(targetItemId: String, feedFilter: FeedFilter): List<String> =
        withContext(backgroundDispatcher) {
            dbRef.feedItemQueries.selectNewerItems(
                targetItemId = targetItemId,
                feedSourceId = feedFilter.getFeedSourceId(),
                feedSourceCategoryId = feedFilter.getCategoryId(),
                isUncategorized = feedFilter.getIsUncategorized(),
                isRead = feedFilter.getIsReadFlag(showReadItems = true),
                isBookmarked = feedFilter.getBookmarkFlag(),
                isHidden = feedFilter.getIsHiddenFromTimelineFlag(),
            ).executeAsList()
        }

    suspend fun getOlderItems(targetItemId: String, feedFilter: FeedFilter): List<String> =
        withContext(backgroundDispatcher) {
            dbRef.feedItemQueries.selectOlderItems(
                targetItemId = targetItemId,
                feedSourceId = feedFilter.getFeedSourceId(),
                feedSourceCategoryId = feedFilter.getCategoryId(),
                isUncategorized = feedFilter.getIsUncategorized(),
                isRead = feedFilter.getIsReadFlag(showReadItems = true),
                isBookmarked = feedFilter.getBookmarkFlag(),
                isHidden = feedFilter.getIsHiddenFromTimelineFlag(),
            ).executeAsList()
        }

    suspend fun markAllNewerAsRead(
        targetItemId: String,
        feedFilter: FeedFilter,
        cloudSessionId: String? = null,
        withCurrentSession: (() -> Unit) -> Unit = { it() },
    ) = cloudMutation(withCurrentSession) {
        val affectedItemIds = if (cloudSessionId == null) {
            emptyList()
        } else {
            dbRef.feedItemQueries.selectNewerItems(
                targetItemId = targetItemId,
                feedSourceId = feedFilter.getFeedSourceId(),
                feedSourceCategoryId = feedFilter.getCategoryId(),
                isUncategorized = feedFilter.getIsUncategorized(),
                isRead = feedFilter.getIsReadFlag(showReadItems = true),
                isBookmarked = feedFilter.getBookmarkFlag(),
                isHidden = feedFilter.getIsHiddenFromTimelineFlag(),
            ).executeAsList()
        }
        dbRef.feedItemQueries.markAllNewerAsRead(
            targetItemId = targetItemId,
            feedSourceId = feedFilter.getFeedSourceId(),
            feedSourceCategoryId = feedFilter.getCategoryId(),
            isUncategorized = feedFilter.getIsUncategorized(),
            isRead = feedFilter.getIsReadFlag(showReadItems = true),
            isBookmarked = feedFilter.getBookmarkFlag(),
            isHidden = feedFilter.getIsHiddenFromTimelineFlag(),
        )
        recordCloudPendingArticleFlags(cloudSessionId, affectedItemIds, CloudArticleFlag.READ, true)
    }

    suspend fun markAllOlderAsRead(
        targetItemId: String,
        feedFilter: FeedFilter,
        cloudSessionId: String? = null,
        withCurrentSession: (() -> Unit) -> Unit = { it() },
    ) = cloudMutation(withCurrentSession) {
        val affectedItemIds = if (cloudSessionId == null) {
            emptyList()
        } else {
            dbRef.feedItemQueries.selectOlderItems(
                targetItemId = targetItemId,
                feedSourceId = feedFilter.getFeedSourceId(),
                feedSourceCategoryId = feedFilter.getCategoryId(),
                isUncategorized = feedFilter.getIsUncategorized(),
                isRead = feedFilter.getIsReadFlag(showReadItems = true),
                isBookmarked = feedFilter.getBookmarkFlag(),
                isHidden = feedFilter.getIsHiddenFromTimelineFlag(),
            ).executeAsList()
        }
        dbRef.feedItemQueries.markAllOlderAsRead(
            targetItemId = targetItemId,
            feedSourceId = feedFilter.getFeedSourceId(),
            feedSourceCategoryId = feedFilter.getCategoryId(),
            isUncategorized = feedFilter.getIsUncategorized(),
            isRead = feedFilter.getIsReadFlag(showReadItems = true),
            isBookmarked = feedFilter.getBookmarkFlag(),
            isHidden = feedFilter.getIsHiddenFromTimelineFlag(),
        )
        recordCloudPendingArticleFlags(cloudSessionId, affectedItemIds, CloudArticleFlag.READ, true)
    }

    suspend fun deleteOldFeedItems(timeThreshold: Long, feedFilter: FeedFilter) =
        try {
            dbRef.transactionWithContext(backgroundDispatcher, suspensionGuardReason = "Clearing old articles") {
                val oldItems = dbRef.feedItemQueries.selectOldItems(
                    threshold = timeThreshold,
                    feedSourceId = feedFilter.getFeedSourceId(),
                    feedSourceCategoryId = feedFilter.getCategoryId(),
                    isHidden = feedFilter.getIsHiddenFromTimelineFlag(),
                    isUncategorized = feedFilter.getIsUncategorized(),
                ).executeAsList()

                val currentTimestamp = Clock.System.now().toEpochMilliseconds()

                oldItems.forEach { item ->
                    dbRef.deletedFeedItemsQueries.insertDeletedFeedItem(
                        url_hash = item.url_hash,
                        deleted_at = currentTimestamp,
                    )
                }
                oldItems.chunked(SQL_BATCH_SIZE).forEach { batch ->
                    dbRef.readStatusPendingActionQueries.deleteReadStatusPendingActionsForFeedItems(
                        batch.map { it.url_hash },
                    )
                }

                dbRef.feedItemQueries.clearOldItems(
                    threshold = timeThreshold,
                    feedSourceId = feedFilter.getFeedSourceId(),
                    feedSourceCategoryId = feedFilter.getCategoryId(),
                    isUncategorized = feedFilter.getIsUncategorized(),
                    isHidden = feedFilter.getIsHiddenFromTimelineFlag(),
                )
            }
        } catch (_: Exception) {
            logger.d { "Error while deleting old feed items" }
        }

    // No tombstones: unlike old items, removed Shorts must come back if the feed returns to the full channel
    suspend fun deleteYouTubeShorts(feedSourceId: String): List<FeedItemId> =
        dbRef.transactionWithContext(backgroundDispatcher, suspensionGuardReason = "Removing YouTube Shorts") {
            val shorts = dbRef.feedItemQueries.selectYouTubeShortsForFeedSource(feedSourceId).executeAsList()
            if (shorts.isNotEmpty()) {
                dbRef.readStatusPendingActionQueries.deleteReadStatusPendingActionsForFeedItems(shorts)
                dbRef.feedItemQueries.deleteByUrlHashes(shorts)
            }
            shorts.map(::FeedItemId)
        }

    suspend fun getOldFeedItem(timeThreshold: Long, feedFilter: FeedFilter) = withContext(backgroundDispatcher) {
        dbRef.feedItemQueries.selectOldItems(
            threshold = timeThreshold,
            feedSourceId = feedFilter.getFeedSourceId(),
            feedSourceCategoryId = feedFilter.getCategoryId(),
            isUncategorized = feedFilter.getIsUncategorized(),
            isHidden = feedFilter.getIsHiddenFromTimelineFlag(),
        ).executeAsList().map { FeedItemId(it.url_hash) }
    }

    suspend fun cleanupOldDeletedItems(monthsToKeep: Int = 6) =
        try {
            dbRef.transactionWithContext(backgroundDispatcher, suspensionGuardReason = "Clearing deleted articles") {
                val thresholdTime = Clock.System.now()
                    .minus(duration = (monthsToKeep * 30).days)
                    .toEpochMilliseconds()

                dbRef.deletedFeedItemsQueries.cleanupOldDeletedItems(thresholdTime)
            }
        } catch (_: Exception) {
            logger.d { "Error while cleaning up old deleted items" }
        }

    suspend fun updateLastSyncTimestamps(feedSourceIds: List<String>, lastSyncTimestamp: Long) =
        dbRef.transactionWithContext(backgroundDispatcher) {
            for (feedSourceId in feedSourceIds) {
                dbRef.feedSourceQueries.updateLastSyncTimestamp(
                    lastSyncTimestamp,
                    feedSourceId,
                )
            }
        }

    suspend fun getFeedSourcesCacheInfo(): List<FeedSourceCacheInfo> = withContext(backgroundDispatcher) {
        dbRef.feedSourceCacheInfoQueries.selectAll()
            .executeAsList()
            .map { cacheInfo ->
                FeedSourceCacheInfo(
                    feedSourceId = cacheInfo.url_hash,
                    etag = cacheInfo.etag,
                    lastModified = cacheInfo.last_modified,
                    validatorsTimestamp = cacheInfo.validators_timestamp,
                    nextFetchTimestamp = cacheInfo.next_fetch_timestamp,
                    backoffTimestamp = cacheInfo.backoff_timestamp,
                    userAgentTier = cacheInfo.user_agent_tier,
                )
            }
    }

    suspend fun updateFeedSourcesCacheInfo(cacheInfoList: List<FeedSourceCacheInfo>) =
        dbRef.transactionWithContext(backgroundDispatcher) {
            cacheInfoList.forEach(::writeCacheInfo)
        }

    private fun writeCacheInfo(cacheInfo: FeedSourceCacheInfo) {
        dbRef.feedSourceCacheInfoQueries.upsertCacheInfo(
            url_hash = cacheInfo.feedSourceId,
            etag = cacheInfo.etag,
            last_modified = cacheInfo.lastModified,
            validators_timestamp = cacheInfo.validatorsTimestamp,
            next_fetch_timestamp = cacheInfo.nextFetchTimestamp,
            backoff_timestamp = cacheInfo.backoffTimestamp,
            user_agent_tier = cacheInfo.userAgentTier,
        )
    }

    suspend fun deleteFeedSource(
        feedSourceId: String,
        cloudSessionId: String? = null,
        withCurrentSession: (() -> Unit) -> Unit = { it() },
    ) = cloudMutation(withCurrentSession, suspensionGuardReason = "Removing feed") {
        val exists = dbRef.feedSourceQueries.selectCloudFieldsById(feedSourceId).executeAsOneOrNull() != null
        dbRef.readStatusPendingActionQueries.deleteReadStatusPendingActionsForFeedSource(feedSourceId)
        dbRef.feedItemQueries.deleteAllWithFeedSource(feedSourceId)
        dbRef.feedSourceCacheInfoQueries.deleteCacheInfo(feedSourceId)
        dbRef.feedSourceQueries.deleteFeedSource(feedSourceId)
        if (exists) {
            recordCloudFeedOrCategoryDeletion(
                sessionId = cloudSessionId,
                entity = CloudFeedOrCategoryEntity.SOURCE,
                id = feedSourceId,
            )
        }
        dbRef.feedRecoveryQueries.deleteStaleRecords()
    }

    suspend fun deleteFeedSourceExcept(feedSourceIds: List<String>) =
        dbRef.transactionWithContext(backgroundDispatcher, suspensionGuardReason = "Removing unsubscribed feeds") {
            deleteFeedSourcesNotIn(feedSourceIds)
            dbRef.feedRecoveryQueries.deleteStaleRecords()
        }

    // Articles are deleted by the ids of the removed feeds, through the feed_source_id index. A
    // `feed_source_id NOT IN (kept)` delete reads every page of feed_item on every sync, and on iOS
    // that kept the database locked long enough for the app to be suspended with it (0xdead10cc).
    private fun deleteFeedSourcesNotIn(keptFeedSourceIds: List<String>) {
        // Write before reading: a deferred WAL transaction that reads first fails with
        // SQLITE_BUSY_SNAPSHOT if the share extension commits before its first write.
        dbRef.feedSourceCacheInfoQueries.deleteAllExcept(keptFeedSourceIds)
        val removedFeedSourceIds = dbRef.feedSourceQueries.selectIdsExcept(keptFeedSourceIds).executeAsList()
        // Android 8-11 SQLite binds at most 999 variables per statement.
        removedFeedSourceIds.chunked(SQL_BATCH_SIZE).forEach { batch ->
            dbRef.readStatusPendingActionQueries.deleteReadStatusPendingActionsForFeedSources(batch)
            dbRef.feedItemQueries.deleteAllWithFeedSources(batch)
        }
        dbRef.feedSourceQueries.deleteAllExcept(keptFeedSourceIds)
    }

    suspend fun selectAllUrlsForFilter(feedFilter: FeedFilter): List<String> = withContext(backgroundDispatcher) {
        dbRef.feedItemQueries
            .selectFeedUrlsForFilter(
                feedSourceId = feedFilter.getFeedSourceId(),
                feedSourceCategoryId = feedFilter.getCategoryId(),
                // Marking read things already read does not make sense, that's why the hardcoded false
                isRead = feedFilter.getIsReadFlag(false),
                isBookmarked = feedFilter.getBookmarkFlag(),
                isUncategorized = feedFilter.getIsUncategorized(),
                isHidden = feedFilter.getIsHiddenFromTimelineFlag(),
            )
            .executeAsList()
    }

    fun observeFeedSourceCategories(): Flow<List<FeedSourceCategory>> =
        dbRef.feedSourceCategoryQueries.selectAll()
            .asFlow()
            .mapToList(backgroundDispatcher)
            .pausedInBackground()
            .map { categories ->
                categories.map {
                    FeedSourceCategory(
                        id = it.id,
                        title = it.title,
                        position = it.position,
                    )
                }
            }
            .flowOn(backgroundDispatcher)

    fun observeCategoriesWithUnreadCount(): Flow<List<CategoryWithUnreadCount>> =
        dbRef.viewQueries.getCategoriesWithUnreadCount()
            .asFlow()
            .mapToList(backgroundDispatcher)
            .pausedInBackground()
            .map { categories ->
                categories.map { category ->
                    CategoryWithUnreadCount(
                        category = FeedSourceCategory(
                            id = category.id,
                            title = category.title,
                            position = category.position,
                        ),
                        unreadCount = category.unread_count,
                    )
                }
            }
            .flowOn(backgroundDispatcher)

    suspend fun getFeedSourceCategories(): List<FeedSourceCategory> =
        withContext(backgroundDispatcher) {
            dbRef.feedSourceCategoryQueries.selectAll()
                .executeAsList()
                .map { categories ->
                    FeedSourceCategory(
                        id = categories.id,
                        title = categories.title,
                        position = categories.position,
                    )
                }
        }

    suspend fun getFeedSourceCategory(categoryId: String): FeedSourceCategory? =
        withContext(backgroundDispatcher) {
            dbRef.feedSourceCategoryQueries.selectById(categoryId)
                .executeAsOneOrNull()
                ?.let { category ->
                    FeedSourceCategory(
                        id = category.id,
                        title = category.title,
                        position = category.position,
                    )
                }
        }

    fun getUnreadFeedCountFlow(feedFilter: FeedFilter): Flow<Long> =
        dbRef.feedItemQueries
            .countUnreadFeeds(
                feedSourceId = feedFilter.getFeedSourceId(),
                feedSourceCategoryId = feedFilter.getCategoryId(),
                bookmarked = feedFilter.getBookmarkFlag(),
                isUncategorized = feedFilter.getIsUncategorized(),
                isHidden = feedFilter.getIsHiddenFromTimelineFlag(),
            )
            .asFlow()
            .catch {
                logger.d(it) { "Something wrong while getting data from Database" }
            }
            .mapToOneOrDefault(0, backgroundDispatcher)
            .pausedInBackground()
            .flowOn(backgroundDispatcher)

    suspend fun deleteCategory(
        id: String,
        cloudSessionId: String? = null,
        withCurrentSession: (() -> Unit) -> Unit = { it() },
    ) = cloudMutation(withCurrentSession) {
        val exists = dbRef.feedSourceCategoryQueries.selectById(id).executeAsOneOrNull() != null
        dbRef.feedSourceQueries.resetCategory(categoryId = id)
        dbRef.feedSourceCategoryQueries.delete(id = id)
        if (exists) {
            recordCloudFeedOrCategoryDeletion(
                sessionId = cloudSessionId,
                entity = CloudFeedOrCategoryEntity.CATEGORY,
                id = id,
            )
        }
    }

    suspend fun getCategoryByName(name: String): FeedSourceCategory? =
        withContext(backgroundDispatcher) {
            dbRef.feedSourceCategoryQueries.getCategoryByName(name)
                .executeAsOneOrNull()
                ?.let { category ->
                    FeedSourceCategory(
                        id = category.id,
                        title = category.title,
                        position = category.position,
                    )
                }
        }

    suspend fun updateCategoryName(
        id: String,
        newName: String,
        cloudSessionId: String? = null,
        withCurrentSession: (() -> Unit) -> Unit = { it() },
    ) = cloudMutation(withCurrentSession) {
        val existing = dbRef.feedSourceCategoryQueries.selectById(id).executeAsOneOrNull()
        dbRef.feedSourceCategoryQueries.updateCategoryName(title = newName, id = id)
        if (existing != null && existing.title != newName) {
            recordCloudFeedOrCategoryUpdates(
                sessionId = cloudSessionId,
                entity = CloudFeedOrCategoryEntity.CATEGORY,
                id = id,
                fields = listOf(CloudFeedOrCategoryField.TITLE to newName),
            )
        }
    }

    suspend fun updateCategoryNameAndId(oldId: String, newId: String, newName: String) =
        dbRef.transactionWithContext(backgroundDispatcher) {
            dbRef.feedSourceCategoryQueries.updateCategoryNameAndId(title = newName, newId = newId, oldId = oldId)
            dbRef.feedSourceQueries.updateCategoryId(newCategoryId = newId, oldCategoryId = oldId)
        }

    suspend fun updateBookmarkStatus(
        feedItemId: FeedItemId,
        isBookmarked: Boolean,
        cloudSessionId: String? = null,
        withCurrentSession: (() -> Unit) -> Unit = { it() },
    ) = cloudMutation(withCurrentSession) {
        dbRef.feedItemQueries.updateBookmarkStatus(
            starred = isBookmarked,
            urlHash = feedItemId.id,
        )
        recordCloudPendingArticleFlags(
            sessionId = cloudSessionId,
            itemIds = listOf(feedItemId.id),
            field = CloudArticleFlag.BOOKMARK,
            value = isBookmarked,
        )
    }

    suspend fun updateFeedSourceName(
        feedSourceId: String,
        newName: String,
        cloudSessionId: String? = null,
        withCurrentSession: (() -> Unit) -> Unit = { it() },
    ) = cloudMutation(withCurrentSession) {
        val existing = dbRef.feedSourceQueries.selectCloudFieldsById(feedSourceId).executeAsOneOrNull()
        dbRef.feedSourceQueries.updateFeedSourceTitle(
            title = newName,
            urlHash = feedSourceId,
        )
        if (existing != null && existing.title != newName) {
            recordCloudFeedOrCategoryUpdates(
                sessionId = cloudSessionId,
                entity = CloudFeedOrCategoryEntity.SOURCE,
                id = feedSourceId,
                fields = listOf(CloudFeedOrCategoryField.TITLE to newName),
            )
        }
    }

    suspend fun updateFeedSource(
        feedSource: FeedSource,
        cloudSessionId: String? = null,
        withCurrentSession: (() -> Unit) -> Unit = { it() },
    ) = cloudMutation(withCurrentSession) {
        val existing = dbRef.feedSourceQueries.selectCloudFieldsById(feedSource.id).executeAsOneOrNull()
        val oldUrl = existing?.url
        if (oldUrl != null && oldUrl != feedSource.url) {
            // Stale validators must not be sent to the new URL
            dbRef.feedSourceCacheInfoQueries.deleteCacheInfo(feedSource.id)
        }
        dbRef.feedSourceQueries.updateFeedSource(
            urlHash = feedSource.id,
            url = feedSource.url,
            title = feedSource.title,
            categoryId = feedSource.category?.id,
        )
        if (existing != null) {
            recordCloudFeedOrCategoryUpdates(
                sessionId = cloudSessionId,
                entity = CloudFeedOrCategoryEntity.SOURCE,
                id = feedSource.id,
                fields = buildList {
                    if (existing.url != feedSource.url) add(CloudFeedOrCategoryField.URL to feedSource.url)
                    if (existing.title != feedSource.title) {
                        add(CloudFeedOrCategoryField.TITLE to feedSource.title)
                    }
                    if (existing.category_id != feedSource.category?.id) {
                        add(CloudFeedOrCategoryField.CATEGORY to feedSource.category?.id)
                    }
                },
            )
        }
        dbRef.feedRecoveryQueries.deleteStaleRecords()
    }

    fun search(
        searchQuery: String,
        feedFilter: FeedFilter? = null,
    ): Flow<List<Search>> =
        dbRef.feedSearchQueries
            .search(
                query = searchQuery.toFtsPrefixQuery(),
                feedSourceId = feedFilter?.getFeedSourceId(),
                feedSourceCategoryId = feedFilter?.getCategoryId(),
                isUncategorized = feedFilter?.getIsUncategorized(),
                isRead = feedFilter?.getIsReadFlag(showReadItems = true),
                isBookmarked = feedFilter?.getBookmarkFlag(),
                isHidden = feedFilter?.getIsHiddenFromTimelineFlag(),
            )
            .asFlow()
            .mapToList(backgroundDispatcher)
            .pausedInBackground()
            .flowOn(backgroundDispatcher)

    private fun String.toFtsPrefixQuery(): String {
        val terms = mutableListOf<String>()
        val token = StringBuilder()
        var tokenContainsLettersOrDigits = false

        fun flushToken() {
            if (tokenContainsLettersOrDigits && token.isNotEmpty()) {
                terms.add(token.toString())
            }
            token.clear()
            tokenContainsLettersOrDigits = false
        }

        for (char in this) {
            when {
                char.isLetterOrDigit() -> {
                    token.append(char)
                    tokenContainsLettersOrDigits = true
                }

                char.isWhitespace() || char == '-' -> flushToken()
                char != '"' && token.isNotEmpty() -> token.append(char)
                else -> flushToken()
            }
        }
        flushToken()

        return terms.joinToString(separator = " ") { "$it*" }
    }

    suspend fun getLastChangeTimestamp(tableName: DatabaseTables): Long? = withContext(backgroundDispatcher) {
        dbRef.syncMetadataQueries.selectLastChangeTimestamp(tableName.tableName)
            .executeAsOneOrNull()?.last_change_timestamp
    }

    suspend fun updateSyncMetadata(table: DatabaseTables, timeStamp: Long) =
        dbRef.transactionWithContext(backgroundDispatcher) {
            dbRef.syncMetadataQueries.insertMetadata(
                table_name = table.tableName,
                last_change_timestamp = timeStamp,
            )
        }

    suspend fun getAllFeedSourceIds(): List<String> = withContext(backgroundDispatcher) {
        dbRef.feedSourceQueries.selectAllUrlHashes().executeAsList()
    }

    suspend fun getFeedItemsForExport(filter: ArticleExportFilter) = withContext(backgroundDispatcher) {
        val isRead = when (filter) {
            ArticleExportFilter.Read -> true
            ArticleExportFilter.Unread -> false
            else -> null
        }
        val isBookmarked = if (filter == ArticleExportFilter.Bookmarked) {
            true
        } else {
            null
        }
        dbRef.feedItemQueries
            .selectFeedItemsForExport(
                isRead = isRead,
                isBookmarked = isBookmarked,
            )
            .executeAsList()
    }

    suspend fun importFeedItemsFromCsv(
        feedItems: List<FeedItemImportData>,
        existingFeedSourceIds: Set<String>,
    ) {
        dbRef.transactionWithContext(backgroundDispatcher, suspensionGuardReason = "Importing articles") {
            feedItems.forEach { item ->
                if (!existingFeedSourceIds.contains(item.feedSourceId)) {
                    logger.d { "Skipping feed item with title: ${item.title} due to missing feed source" }
                    return@forEach
                }

                // SQLite REPLACE does not run delete triggers unless recursive triggers are enabled,
                // so drop the stale search entry here; the insert trigger indexes the new row.
                dbRef.feedSearchQueries.deleteSearchEntryForImport(item.urlHash)
                dbRef.feedItemQueries.insertOrReplaceFeedItem(
                    url_hash = item.urlHash,
                    url = item.url,
                    title = item.title,
                    subtitle = item.subtitle,
                    content = null,
                    image_url = item.imageUrl,
                    feed_source_id = item.feedSourceId,
                    is_read = item.isRead,
                    is_bookmarked = item.isBookmarked,
                    pub_date = item.pubDateMillis,
                    comments_url = item.commentsUrl,
                    notification_sent = item.notificationSent,
                    is_blocked = item.isBlocked,
                    content_fetched = false,
                )
            }
        }
    }

    suspend fun getAllCategoryIds(): List<String> = withContext(backgroundDispatcher) {
        dbRef.feedSourceCategoryQueries.selectAllIds().executeAsList()
    }

    suspend fun updateCategoryPositions(idsWithPosition: List<Pair<String, Int>>) =
        dbRef.transactionWithContext(backgroundDispatcher) {
            idsWithPosition.forEach { (id, position) ->
                dbRef.feedSourceCategoryQueries.updateCategoryPosition(
                    position = position,
                    id = id,
                )
            }
        }

    suspend fun updatePinnedPositions(orderedIds: List<String>) =
        dbRef.transactionWithContext(backgroundDispatcher) {
            orderedIds.forEachIndexed { index, id ->
                dbRef.feedSourcePreferencesQueries.updatePinnedPosition(
                    position = index,
                    feedSourceId = id,
                )
            }
        }

    suspend fun updateFeedSourcePositions(orderedIds: List<String>) =
        dbRef.transactionWithContext(backgroundDispatcher) {
            orderedIds.forEachIndexed { index, id ->
                dbRef.feedSourceQueries.updateFeedSourcePosition(
                    position = index,
                    urlHash = id,
                )
            }
        }

    suspend fun updateFeedItemReadAndBookmarked(
        syncedFeedItems: List<SyncedFeedItem>,
        cloudSessionId: String? = null,
        replaceAll: Boolean = false,
        withCurrentSession: (() -> Unit) -> Unit = { it() },
    ) = cloudMutation(withCurrentSession, suspensionGuardReason = "Syncing article status") {
        if (replaceAll) {
            dbRef.feedItemQueries.resetAllFeedItemFlags()
        }
        syncedFeedItems.forEach { syncedFeedItem ->
            dbRef.feedItemQueries.updateFeedItemReadAndBookmarked(
                isRead = syncedFeedItem.isRead,
                isBookmarked = syncedFeedItem.isBookmarked,
                urlHash = syncedFeedItem.id,
            )
        }
        if (cloudSessionId != null) {
            dbRef.cloudPendingArticleFlagQueries.selectCloudPendingArticleFlags(
                sessionId = cloudSessionId,
                mapper = { itemId, field, value, revision ->
                    CloudPendingArticleFlag(itemId, field, value, revision)
                },
            )
                .executeAsList()
                .forEach { pendingField ->
                    when (pendingField.field) {
                        CloudArticleFlag.READ -> dbRef.feedItemQueries.updateReadStatus(
                            urlHash = pendingField.itemId,
                            isRead = pendingField.value,
                        )

                        CloudArticleFlag.BOOKMARK -> dbRef.feedItemQueries.updateBookmarkStatus(
                            urlHash = pendingField.itemId,
                            starred = pendingField.value,
                        )
                    }
                }
        }
    }

    suspend fun getFeedItemsForSync(): List<SyncedFeedItem> = withContext(backgroundDispatcher) {
        dbRef.feedItemQueries.selectForSync()
            .executeAsList()
            .map { queryResult ->
                SyncedFeedItem(
                    id = queryResult.url_hash,
                    isRead = queryResult.is_read,
                    isBookmarked = queryResult.is_bookmarked,
                )
            }
    }

    suspend fun getAllFeedItemFlagsForCloud(): List<SyncedFeedItem> = withContext(backgroundDispatcher) {
        dbRef.feedItemQueries.selectAllFeedItemFlagsForCloud()
            .executeAsList()
            .map { queryResult ->
                SyncedFeedItem(
                    id = queryResult.url_hash,
                    isRead = queryResult.is_read,
                    isBookmarked = queryResult.is_bookmarked,
                )
            }
    }

    /**
     * Applies the server's unread list. Articles in [protectedIds] or with a pending read action keep
     * their state. When the list was cut short ([isComplete] is false), the articles it does not
     * contain are left alone, because they can still be unread on the server.
     */
    suspend fun updateFeedItemReadStatus(
        feedItemIds: List<String>,
        isComplete: Boolean = true,
        protectedIds: Set<String> = emptySet(),
    ) = dbRef.transactionWithContext(backgroundDispatcher, suspensionGuardReason = "Syncing read status") {
        feedItemIds.forEach { feedItemId ->
            dbRef.feedItemStatusQueries.insertFeedItemStatus(
                feed_item_id = feedItemId,
                type = FeedItemStatusType.UNREAD,
            )
        }
        withFeedItemIdsForChecks(protectedIds) {
            dbRef.feedItemQueries.markListedAsUnread()
            if (isComplete) {
                dbRef.feedItemQueries.markUnlistedAsRead()
            }
        }
        dbRef.feedItemStatusQueries.deleteAllStatuses()
    }

    /** Applies the server's bookmark list, with the same rules as [updateFeedItemReadStatus]. */
    suspend fun updateFeedItemBookmarkStatus(
        feedItemIds: List<String>,
        isComplete: Boolean = true,
        protectedIds: Set<String> = emptySet(),
    ) = dbRef.transactionWithContext(backgroundDispatcher, suspensionGuardReason = "Syncing bookmarks") {
        feedItemIds.forEach { feedItemId ->
            dbRef.feedItemStatusQueries.insertFeedItemStatus(
                feed_item_id = feedItemId,
                type = FeedItemStatusType.STARRED,
            )
        }
        withFeedItemIdsForChecks(protectedIds) {
            dbRef.feedItemQueries.markListedAsBookmarked()
            if (isComplete) {
                dbRef.feedItemQueries.markUnlistedAsNotBookmarked()
            }
        }
        dbRef.feedItemStatusQueries.deleteAllStatuses()
    }

    suspend fun deleteAllCloudSubscriptions(
        sessionId: String,
        withCurrentSession: (() -> Unit) -> Unit = { it() },
    ) = cloudMutation(withCurrentSession, suspensionGuardReason = "Removing all feeds") {
        val sourceIds = dbRef.feedSourceQueries.selectAllUrlHashes().executeAsList()
        val categoryIds = dbRef.feedSourceCategoryQueries.selectAllIds().executeAsList()
        recordCloudFeedAndCategoryDeletions(
            sessionId = sessionId,
            entities = sourceIds.map { CloudFeedOrCategoryEntity.SOURCE to it } +
                categoryIds.map { CloudFeedOrCategoryEntity.CATEGORY to it },
        )
        dbRef.readStatusPendingActionQueries.deleteAllReadStatusPendingActions()
        dbRef.feedItemQueries.deleteAll()
        dbRef.feedSourceCategoryQueries.deleteAll()
        dbRef.feedSourceCacheInfoQueries.deleteAll()
        dbRef.feedSourceQueries.deleteAll()
    }

    suspend fun deleteAll() = dbRef.transactionWithContext(
        coroutineContext = backgroundDispatcher,
        suspensionGuardReason = "Removing all data",
    ) {
        dbRef.readStatusPendingActionQueries.deleteAllReadStatusPendingActions()
        dbRef.cloudPendingArticleFlagQueries.deleteAllCloudPendingArticleFlags()
        dbRef.cloudPendingFeedOrCategoryChangeQueries.deleteAllCloudPendingFeedAndCategoryChanges()
        dbRef.cloudPendingArticleFlagQueries.deleteAllCloudSyncStates()
        dbRef.feedItemQueries.deleteAll()
        dbRef.feedSourceCategoryQueries.deleteAll()
        dbRef.feedSourceCacheInfoQueries.deleteAll()
        dbRef.feedSourceQueries.deleteAll()
    }

    suspend fun deleteAllE2eData() = dbRef.transactionWithContext(backgroundDispatcher) {
        dbRef.readStatusPendingActionQueries.deleteAllReadStatusPendingActions()
        dbRef.cloudPendingArticleFlagQueries.deleteAllCloudPendingArticleFlags()
        dbRef.cloudPendingFeedOrCategoryChangeQueries.deleteAllCloudPendingFeedAndCategoryChanges()
        dbRef.cloudPendingArticleFlagQueries.deleteAllCloudSyncStates()
        dbRef.contentPrefetchQueueQueries.clearQueue()
        dbRef.feedItemStatusQueries.deleteAllStatuses()
        dbRef.feedItemTempQueries.clearTempFeedItemIds()
        dbRef.deletedFeedItemsQueries.deleteAllDeletedFeedItems()
        dbRef.feedItemQueries.deleteAll()
        dbRef.feedSourcePreferencesQueries.deleteAllPreferences()
        dbRef.feedSourceCategoryQueries.deleteAll()
        dbRef.feedSourceCacheInfoQueries.deleteAll()
        dbRef.feedSourceQueries.deleteAll()
        dbRef.blockedWordQueries.deleteAllBlockedKeywords()
        dbRef.syncMetadataQueries.deleteAllMetadata()
    }

    suspend fun insertFeedSourcePreference(
        feedSourceId: String,
        articleOpenMode: ArticleOpenMode,
        isHidden: Boolean,
        isPinned: Boolean,
        isNotificationEnabled: Boolean,
        isHideImagesEnabled: Boolean,
    ) = dbRef.transactionWithContext(backgroundDispatcher) {
        val wasNotificationEnabled = isNotificationEnabled(feedSourceId)
        dbRef.feedSourcePreferencesQueries.insertPreference(
            feed_source_id = feedSourceId,
            article_open_mode = articleOpenMode,
            is_hidden = isHidden,
            is_pinned = isPinned,
            notifications_enabled = isNotificationEnabled,
            hide_images = isHideImagesEnabled,
        )
        dbRef.feedSourcePreferencesQueries.updatePreference(
            feedSourceId = feedSourceId,
            articleOpenMode = articleOpenMode,
            isHidden = isHidden,
            isPinned = isPinned,
            notificationsEnabled = isNotificationEnabled,
            hideImages = isHideImagesEnabled,
        )
        if (isNotificationEnabled && !wasNotificationEnabled) {
            dbRef.feedItemQueries.markFeedSourceItemsNotified(feedSourceId)
        }
    }

    suspend fun setKeepUnreadOnScroll(feedSourceId: String, enabled: Boolean) =
        dbRef.transactionWithContext(backgroundDispatcher) {
            dbRef.feedSourcePreferencesQueries.insertKeepUnreadOnScrollPreference(
                feed_source_id = feedSourceId,
                keep_unread_on_scroll = enabled,
            )
            dbRef.feedSourcePreferencesQueries.updateKeepUnreadOnScroll(
                keepUnreadOnScroll = enabled,
                feedSourceId = feedSourceId,
            )
        }

    suspend fun isKeepUnreadOnScrollEnabled(feedSourceId: String): Boolean = withContext(backgroundDispatcher) {
        dbRef.feedSourcePreferencesQueries
            .isKeepUnreadOnScrollEnabled(feedSourceId)
            .executeAsOneOrNull() ?: false
    }

    fun getKeepUnreadOnScrollFeedSourceIdsFlow(): Flow<Set<String>> =
        dbRef.feedSourcePreferencesQueries
            .getKeepUnreadOnScrollFeedSourceIds()
            .asFlow()
            .catch {
                logger.d(it) { "Something wrong while getting data from Database" }
            }
            .mapToList(backgroundDispatcher)
            .pausedInBackground()
            .map { ids -> ids.toSet() }
            .flowOn(backgroundDispatcher)

    suspend fun deleteCategoriesExcept(categoryIds: List<String>) = dbRef.transactionWithContext(backgroundDispatcher) {
        dbRef.feedSourceCategoryQueries.deleteAllExcept(categoryIds)
    }

    suspend fun getFeedSourcesByCategory(categoryId: String) = withContext(backgroundDispatcher) {
        dbRef.feedSourceQueries
            .selectByCategory(categoryId)
            .executeAsList()
            .map { feedSource ->
                FeedSource(
                    id = feedSource.url_hash,
                    url = feedSource.url,
                    title = feedSource.feed_source_title,
                    category = FeedSourceCategory(
                        id = requireNotNull(feedSource.category_id),
                        title = requireNotNull(feedSource.category_title),
                        position = feedSource.category_position ?: 0,
                    ),
                    lastSyncTimestamp = feedSource.last_sync_timestamp,
                    logoUrl = feedSource.feed_source_logo_url,
                    fetchFailed = feedSource.fetch_failed,
                    articleOpenMode = feedSource.article_open_mode ?: ArticleOpenMode.DEFAULT,
                    isHiddenFromTimeline = feedSource.is_hidden ?: false,
                    isPinned = feedSource.is_pinned ?: false,
                    isNotificationEnabled = feedSource.notifications_enabled ?: false,
                    isHideImagesEnabled = feedSource.hide_images ?: false,
                    pinnedPosition = feedSource.pinned_position ?: 0,
                    position = feedSource.feed_source_position,
                    websiteUrl = feedSource.feed_source_website_url,
                )
            }
    }

    fun observeFeedItemReadStatus(feedItemId: String): Flow<Boolean?> =
        dbRef.feedItemQueries.selectFeedItemReadStatus(feedItemId)
            .asFlow()
            .mapToOneOrNull(backgroundDispatcher)
            .pausedInBackground()
            .distinctUntilChanged()

    suspend fun getFeedItemUrlInfo(feedId: String): FeedItemUrlInfo? = withContext(backgroundDispatcher) {
        dbRef.feedItemQueries
            .getFeedUrl(feedId)
            .executeAsOneOrNull()?.let { url ->
                FeedItemUrlInfo(
                    id = url.url_hash,
                    url = url.url,
                    title = url.title,
                    isBookmarked = url.is_bookmarked,
                    articleOpenMode = url.feed_source_article_open_mode ?: ArticleOpenMode.DEFAULT,
                    commentsUrl = url.comments_url,
                    imageUrl = url.image_url,
                    feedSourceTitle = url.feed_source_title,
                    feedSourceBaseUrl = url.feed_source_website_url ?: url.feed_source_url,
                )
            }
    }

    suspend fun updateNotificationEnabledStatus(feedSourceId: String, enabled: Boolean) =
        dbRef.transactionWithContext(backgroundDispatcher) {
            setNotificationEnabled(feedSourceId, enabled)
        }

    suspend fun updateFeedSourceFetchFailed(feedSourceId: String, fetchFailed: Boolean) =
        dbRef.transactionWithContext(backgroundDispatcher) {
            dbRef.feedSourceQueries.setFetchFailed(
                urlHash = feedSourceId,
                fetchFailed = fetchFailed,
            )
        }

    suspend fun updateAllNotificationsEnabledStatus(enabled: Boolean) =
        dbRef.transactionWithContext(backgroundDispatcher) {
            val feedSources = dbRef.feedSourceQueries.selectAllUrlHashes().executeAsList()
            feedSources.forEach { feedSourceId ->
                setNotificationEnabled(feedSourceId, enabled)
            }
        }

    private fun isNotificationEnabled(feedSourceId: String): Boolean =
        dbRef.feedSourcePreferencesQueries
            .getPreference(feedSourceId)
            .executeAsOneOrNull()
            ?.notifications_enabled == true

    // Must run inside a transaction. Turning notifications on marks the feed's existing articles as
    // notified, so only articles fetched afterwards are announced.
    private fun setNotificationEnabled(feedSourceId: String, enabled: Boolean) {
        val feedSourcePreference = dbRef.feedSourcePreferencesQueries
            .getPreference(feedSourceId)
            .executeAsOneOrNull()
        if (feedSourcePreference == null) {
            dbRef.feedSourcePreferencesQueries.insertNotificationEnabledPreference(
                feed_source_id = feedSourceId,
                notifications_enabled = enabled,
            )
        } else {
            dbRef.feedSourcePreferencesQueries.updateNotificationEnabledStatus(
                feedSourceId = feedSourceId,
                enabled = enabled,
            )
        }
        if (enabled && feedSourcePreference?.notifications_enabled != true) {
            dbRef.feedItemQueries.markFeedSourceItemsNotified(feedSourceId)
        }
    }

    suspend fun addBlockedWord(word: String) =
        dbRef.transactionWithContext(backgroundDispatcher) {
            dbRef.blockedWordQueries.insertBlockedKeyword(
                keyword = word,
            )
        }

    suspend fun removeBlockedWord(keyword: String) = dbRef.transactionWithContext(backgroundDispatcher) {
        dbRef.blockedWordQueries.deleteBlockedKeyword(keyword)
    }

    fun observeBlockedWords(): Flow<List<String>> =
        dbRef.blockedWordQueries
            .selectBlockedKeywords()
            .asFlow()
            .catch {
                logger.d(it) { "Something wrong while observing blocked words from Database" }
            }
            .mapToList(backgroundDispatcher)
            .pausedInBackground()
            .flowOn(backgroundDispatcher)

    suspend fun getFeedSourceToNotify(): List<FeedSourceToNotify> = withContext(backgroundDispatcher) {
        dbRef.feedItemQueries.selectFeedSourceToNotify()
            .executeAsList()
            .map { item ->
                FeedSourceToNotify(
                    feedSourceId = item.feed_source_id,
                    feedSourceTitle = item.feed_source_title,
                    categoryId = item.feed_source_category_id,
                    categoryTitle = item.feed_source_category_title,
                )
            }
    }

    suspend fun getArticlesToNotify(): List<ArticleToNotify> = withContext(backgroundDispatcher) {
        dbRef.feedItemQueries.selectArticlesToNotify().executeAsList().map { item ->
            ArticleToNotify(
                id = item.id,
                title = item.title,
                feedSourceTitle = item.feed_source_title,
                imageUrl = item.image_url,
            )
        }
    }

    suspend fun getUnreadItemIds(ids: List<String>): Set<String> = withContext(backgroundDispatcher) {
        ids.chunked(ArticleNotificationPolicy.ACK_CHUNK_SIZE).flatMapTo(mutableSetOf()) { chunk ->
            dbRef.feedItemQueries.selectUnreadItemIds(chunk).executeAsList()
        }
    }

    /** The ids that are stored, or were deleted locally and must not be fetched again. */
    suspend fun getKnownFeedItemIds(ids: List<String>): Set<String> = withContext(backgroundDispatcher) {
        // The query binds each chunk twice; keep it well below SQLite's bound-variable limit.
        ids.chunked(KNOWN_IDS_CHUNK_SIZE).flatMapTo(mutableSetOf()) { chunk ->
            dbRef.feedItemQueries.selectKnownItemIds(chunk).executeAsList()
        }
    }

    suspend fun markArticleItemsAsNotified(ids: List<String>) {
        if (ids.isEmpty()) return

        dbRef.transactionWithContext(
            coroutineContext = backgroundDispatcher,
            suspensionGuardReason = "FeedFlow article notification acknowledgement",
        ) {
            ids.chunked(ArticleNotificationPolicy.ACK_CHUNK_SIZE).forEach { chunk ->
                dbRef.feedItemQueries.markArticleItemsNotified(chunk)
            }
        }
    }

    suspend fun markFeedItemsAsNotified() =
        dbRef.transactionWithContext(backgroundDispatcher) {
            dbRef.feedItemQueries.markFeedItemsNotified()
        }

    /**
     * Pass [suspensionGuardReason] for transactions that scale with the number of feed items:
     * those run long enough to still be holding the SQLite lock when iOS suspends the app,
     * which gets the process killed (0xdead10cc). Short transactions should leave it null,
     * since asserting background time is not free.
     */
    private suspend fun cloudMutation(
        withCurrentSession: (() -> Unit) -> Unit,
        suspensionGuardReason: String? = null,
        body: () -> Unit,
    ) = dbRef.transactionWithContext(
        coroutineContext = backgroundDispatcher,
        suspensionGuardReason = suspensionGuardReason,
    ) {
        withCurrentSession(body)
    }

    private suspend fun <T> Transacter.transactionWithContext(
        coroutineContext: CoroutineContext,
        noEnclosing: Boolean = false,
        suspensionGuardReason: String? = null,
        body: TransactionWithReturn<T>.() -> T,
    ): T =
        withContext(coroutineContext) {
            val label = suspensionGuardReason ?: "unnamed"
            val start = TimeSource.Monotonic.markNow()
            val result = try {
                if (suspensionGuardReason == null) {
                    this@transactionWithContext.transactionWithResult(noEnclosing, body)
                } else {
                    withSuspensionGuard(suspensionGuardReason) {
                        this@transactionWithContext.transactionWithResult(noEnclosing, body)
                    }
                }
            } catch (e: DatabaseTransactionException) {
                throw e
            } catch (e: Throwable) {
                if (e.isDatabaseFailure()) {
                    throw DatabaseTransactionException(label, start.elapsedNow().inWholeMilliseconds, e)
                }
                throw e
            }
            val elapsed = start.elapsedNow()
            if (elapsed > SLOW_TRANSACTION) {
                // Constant text: Sentry groups message events by it, so the duration goes to the debug log.
                logger.w { "Slow database transaction ($label)" }
                logger.d { "Slow database transaction ($label): ${elapsed.inWholeMilliseconds} ms" }
            }
            result
        }

    private fun recordCloudPendingArticleFlags(
        sessionId: String?,
        itemIds: List<String>,
        field: CloudArticleFlag,
        value: Boolean,
    ) {
        if (sessionId == null || itemIds.isEmpty()) return

        dbRef.cloudPendingArticleFlagQueries.incrementCloudRevision(sessionId)
        val revision = dbRef.cloudPendingArticleFlagQueries.selectCloudRevision(sessionId).executeAsOne()
        itemIds.forEach { itemId ->
            dbRef.cloudPendingArticleFlagQueries.insertOrReplaceCloudPendingArticleFlag(
                sessionId = sessionId,
                itemId = itemId,
                field = field,
                value = value,
                revision = revision,
            )
        }
    }

    private fun upsertCategory(
        category: FeedSourceCategory,
        cloudSessionId: String?,
    ) {
        val existing = dbRef.feedSourceCategoryQueries.selectById(category.id).executeAsOneOrNull()
        dbRef.feedSourceCategoryQueries.insertFeedSourceCategory(
            id = category.id,
            title = category.title,
        )
        dbRef.feedSourceCategoryQueries.updateCategoryName(
            id = category.id,
            title = category.title,
        )
        val updated = dbRef.feedSourceCategoryQueries.selectById(category.id).executeAsOneOrNull()
        if (existing == null && updated != null) {
            recordCloudFeedOrCategoryCreation(
                sessionId = cloudSessionId,
                entity = CloudFeedOrCategoryEntity.CATEGORY,
                id = category.id,
                fields = listOf(CloudFeedOrCategoryField.TITLE to updated.title),
            )
        } else if (existing != null && updated != null && existing.title != updated.title) {
            recordCloudFeedOrCategoryUpdates(
                sessionId = cloudSessionId,
                entity = CloudFeedOrCategoryEntity.CATEGORY,
                id = category.id,
                fields = listOf(CloudFeedOrCategoryField.TITLE to updated.title),
            )
        }
    }

    private fun insertEmbeddedCategoryIfNeeded(
        category: FeedSourceCategory,
        cloudSessionId: String?,
    ) {
        if (cloudSessionId == null ||
            dbRef.feedSourceCategoryQueries.selectById(category.id).executeAsOneOrNull() != null
        ) {
            return
        }

        dbRef.feedSourceCategoryQueries.insertFeedSourceCategory(
            id = category.id,
            title = category.title,
        )
        val inserted = dbRef.feedSourceCategoryQueries.selectById(category.id).executeAsOneOrNull() ?: return
        recordCloudFeedOrCategoryCreation(
            sessionId = cloudSessionId,
            entity = CloudFeedOrCategoryEntity.CATEGORY,
            id = category.id,
            fields = listOf(CloudFeedOrCategoryField.TITLE to inserted.title),
        )
    }

    private fun selectCloudPendingFeedAndCategoryChanges(sessionId: String): List<CloudPendingFeedOrCategoryChange> =
        dbRef.cloudPendingFeedOrCategoryChangeQueries.selectCloudPendingFeedAndCategoryChanges(
            sessionId = sessionId,
            mapper = { entity, id, field, value, revision ->
                CloudPendingFeedOrCategoryChange(
                    entity = entity,
                    id = id,
                    field = field,
                    value = value,
                    revision = revision,
                )
            },
        ).executeAsList()

    private fun recordCloudFeedOrCategoryCreation(
        sessionId: String?,
        entity: CloudFeedOrCategoryEntity,
        id: String,
        fields: List<Pair<CloudFeedOrCategoryField, String?>>,
    ) {
        if (sessionId == null) return

        dbRef.cloudPendingFeedOrCategoryChangeQueries.deleteCloudPendingFeedAndCategoryChangesForEntity(
            sessionId = sessionId,
            entity = entity,
            id = id,
        )
        val revision = nextCloudRevision(sessionId)
        insertCloudPendingFeedOrCategoryChange(sessionId, entity, id, CloudFeedOrCategoryField.EXISTS, "1", revision)
        fields.forEach { (field, value) ->
            insertCloudPendingFeedOrCategoryChange(sessionId, entity, id, field, value, revision)
        }
    }

    private fun recordCloudFeedOrCategoryUpdates(
        sessionId: String?,
        entity: CloudFeedOrCategoryEntity,
        id: String,
        fields: List<Pair<CloudFeedOrCategoryField, String?>>,
    ) {
        if (sessionId == null || fields.isEmpty()) return

        val revision = nextCloudRevision(sessionId)
        fields.forEach { (field, value) ->
            insertCloudPendingFeedOrCategoryChange(sessionId, entity, id, field, value, revision)
        }
    }

    private fun recordCloudFeedOrCategoryDeletion(
        sessionId: String?,
        entity: CloudFeedOrCategoryEntity,
        id: String,
    ) {
        if (sessionId == null) return
        recordCloudFeedAndCategoryDeletions(sessionId, listOf(entity to id))
    }

    private fun recordCloudFeedAndCategoryDeletions(
        sessionId: String,
        entities: List<Pair<CloudFeedOrCategoryEntity, String>>,
    ) {
        if (entities.isEmpty()) return

        val revision = nextCloudRevision(sessionId)
        entities.forEach { (entity, id) ->
            dbRef.cloudPendingFeedOrCategoryChangeQueries.deleteCloudPendingFeedAndCategoryChangesForEntity(
                sessionId = sessionId,
                entity = entity,
                id = id,
            )
            insertCloudPendingFeedOrCategoryChange(
                sessionId,
                entity,
                id,
                CloudFeedOrCategoryField.EXISTS,
                "0",
                revision,
            )
        }
    }

    private fun nextCloudRevision(sessionId: String): Long {
        dbRef.cloudPendingArticleFlagQueries.incrementCloudRevision(sessionId)
        return dbRef.cloudPendingArticleFlagQueries.selectCloudRevision(sessionId).executeAsOne()
    }

    private fun insertCloudPendingFeedOrCategoryChange(
        sessionId: String,
        entity: CloudFeedOrCategoryEntity,
        id: String,
        field: CloudFeedOrCategoryField,
        value: String?,
        revision: Long,
    ) {
        dbRef.cloudPendingFeedOrCategoryChangeQueries.insertOrReplaceCloudPendingFeedOrCategoryChange(
            sessionId = sessionId,
            entity = entity,
            id = id,
            field = field,
            value = value,
            revision = revision,
        )
    }

    private fun FeedFilter.getFeedSourceId(): String? {
        return when (this) {
            is FeedFilter.Source -> feedSource.id

            is FeedFilter.Category,
            FeedFilter.Timeline,
            FeedFilter.Read,
            FeedFilter.Bookmarks,
            FeedFilter.Uncategorized,
            -> null
        }
    }

    private fun FeedFilter.getCategoryId(): String? {
        return when (this) {
            is FeedFilter.Category -> feedCategory.id

            is FeedFilter.Source,
            FeedFilter.Timeline,
            FeedFilter.Read,
            FeedFilter.Bookmarks,
            FeedFilter.Uncategorized,
            -> null
        }
    }

    private fun FeedFilter.getIsReadFlag(showReadItems: Boolean): Boolean? {
        return when (this) {
            is FeedFilter.Read -> true

            is FeedFilter.Bookmarks -> null

            is FeedFilter.Category,
            is FeedFilter.Source,
            FeedFilter.Timeline,
            FeedFilter.Uncategorized,
            -> if (showReadItems) {
                null
            } else {
                false
            }
        }
    }

    private fun FeedFilter.getIsHiddenFromTimelineFlag(): Long? {
        return when (this) {
            is FeedFilter.Timeline -> 0

            is FeedFilter.Bookmarks,
            is FeedFilter.Category,
            is FeedFilter.Source,
            FeedFilter.Read,
            FeedFilter.Uncategorized,
            -> null
        }
    }

    private fun FeedFilter.getBookmarkFlag(): Boolean? {
        return when (this) {
            is FeedFilter.Bookmarks -> true

            is FeedFilter.Category,
            is FeedFilter.Source,
            FeedFilter.Timeline,
            FeedFilter.Read,
            FeedFilter.Uncategorized,
            -> null
        }
    }

    private fun FeedFilter.getIsUncategorized(): Long? {
        return when (this) {
            FeedFilter.Uncategorized -> 1L

            is FeedFilter.Category,
            is FeedFilter.Source,
            FeedFilter.Timeline,
            FeedFilter.Read,
            FeedFilter.Bookmarks,
            -> null
        }
    }

    private fun transformToFeedSource(feedSource: SelectFeedUrls): FeedSource {
        val category = if (feedSource.category_title != null && feedSource.category_id != null) {
            FeedSourceCategory(
                id = requireNotNull(feedSource.category_id),
                title = requireNotNull(feedSource.category_title),
                position = feedSource.category_position ?: 0,
            )
        } else {
            null
        }

        return FeedSource(
            id = feedSource.url_hash,
            url = feedSource.url,
            title = feedSource.feed_source_title,
            category = category,
            lastSyncTimestamp = feedSource.last_sync_timestamp,
            logoUrl = feedSource.feed_source_logo_url,
            websiteUrl = feedSource.feed_source_website_url,
            fetchFailed = feedSource.fetch_failed,
            articleOpenMode = feedSource.article_open_mode ?: ArticleOpenMode.DEFAULT,
            isHiddenFromTimeline = feedSource.is_hidden ?: false,
            isPinned = feedSource.is_pinned ?: false,
            isNotificationEnabled = feedSource.notifications_enabled ?: false,
            isHideImagesEnabled = feedSource.hide_images ?: false,
            pinnedPosition = feedSource.pinned_position ?: 0,
            position = feedSource.feed_source_position,
        )
    }

    private fun transformToFeedSource(feedSource: SelectFeedSourceById): FeedSource {
        val category = if (feedSource.category_title != null && feedSource.category_id != null) {
            FeedSourceCategory(
                id = requireNotNull(feedSource.category_id),
                title = requireNotNull(feedSource.category_title),
                position = feedSource.category_position ?: 0,
            )
        } else {
            null
        }

        return FeedSource(
            id = feedSource.url_hash,
            url = feedSource.url,
            title = feedSource.feed_source_title,
            category = category,
            lastSyncTimestamp = feedSource.last_sync_timestamp,
            logoUrl = feedSource.feed_source_logo_url,
            websiteUrl = feedSource.feed_source_website_url,
            fetchFailed = feedSource.fetch_failed,
            articleOpenMode = feedSource.article_open_mode ?: ArticleOpenMode.DEFAULT,
            isHiddenFromTimeline = feedSource.is_hidden ?: false,
            isPinned = feedSource.is_pinned ?: false,
            isNotificationEnabled = feedSource.notifications_enabled ?: false,
            isHideImagesEnabled = feedSource.hide_images ?: false,
            pinnedPosition = feedSource.pinned_position ?: 0,
            position = feedSource.feed_source_position,
        )
    }

    private fun transformToFeedSourceWithCount(feedSource: GetFeedSourcesWithUnreadCount): FeedSource {
        val category = if (feedSource.category_title != null && feedSource.category_id != null) {
            FeedSourceCategory(
                id = requireNotNull(feedSource.category_id),
                title = requireNotNull(feedSource.category_title),
                position = feedSource.category_position ?: 0,
            )
        } else {
            null
        }

        return FeedSource(
            id = feedSource.url_hash,
            url = feedSource.url,
            title = feedSource.feed_source_title,
            category = category,
            lastSyncTimestamp = feedSource.last_sync_timestamp,
            logoUrl = feedSource.feed_source_logo_url,
            websiteUrl = feedSource.feed_source_website_url,
            fetchFailed = feedSource.fetch_failed,
            articleOpenMode = feedSource.article_open_mode ?: ArticleOpenMode.DEFAULT,
            isHiddenFromTimeline = feedSource.is_hidden ?: false,
            isPinned = feedSource.is_pinned ?: false,
            isNotificationEnabled = feedSource.notifications_enabled ?: false,
            isHideImagesEnabled = feedSource.hide_images ?: false,
            pinnedPosition = feedSource.pinned_position ?: 0,
            position = feedSource.feed_source_position,
        )
    }

    suspend fun setFeedFetchFailed(feedSourceId: String, failed: Boolean) =
        dbRef.transactionWithContext(backgroundDispatcher) {
            dbRef.feedSourceQueries.setFetchFailed(
                fetchFailed = failed,
                urlHash = feedSourceId,
            )
        }

    suspend fun updateFeedSourceLogoUrl(feedSourceId: String, logoUrl: String?) =
        dbRef.transactionWithContext(backgroundDispatcher) {
            dbRef.feedSourceQueries.updateLogoUrl(
                logoUrl = logoUrl,
                urlHash = feedSourceId,
            )
        }

    suspend fun updateFeedSourceLogoUrls(urls: List<Pair<String, String?>>) {
        dbRef.transactionWithContext(backgroundDispatcher) {
            urls.forEach { (urlHash, logoUrl) ->
                dbRef.feedSourceQueries.updateLogoUrl(
                    logoUrl = logoUrl,
                    urlHash = urlHash,
                )
            }
        }
    }

    suspend fun updateFeedSourceWebsiteUrl(feedSourceId: String, websiteUrl: String?) =
        dbRef.transactionWithContext(backgroundDispatcher) {
            dbRef.feedSourceQueries.updateWebsiteUrl(
                websiteUrl = websiteUrl,
                urlHash = feedSourceId,
            )
        }

    suspend fun updateContentFetchedStatus(feedItemId: String, fetched: Boolean) =
        dbRef.transactionWithContext(backgroundDispatcher) {
            dbRef.feedItemQueries.updateContentFetchedStatus(
                contentFetched = fetched,
                urlHash = feedItemId,
            )
        }

    suspend fun insertPrefetchQueueItems(items: List<PrefetchQueueItem>, currentTimeMillis: Long) =
        dbRef.transactionWithContext(backgroundDispatcher, suspensionGuardReason = "Queueing article prefetch") {
            items.forEach { item ->
                dbRef.contentPrefetchQueueQueries.insertQueueItem(
                    feed_item_id = item.feedItemId,
                    url = item.url,
                    created_at = currentTimeMillis,
                )
            }
        }

    suspend fun getNextPrefetchBatch(): List<PrefetchQueueItem> =
        withContext(backgroundDispatcher) {
            dbRef.contentPrefetchQueueQueries
                .selectNextBatch()
                .executeAsList()
                .map { result ->
                    PrefetchQueueItem(
                        feedItemId = result.feed_item_id,
                        url = result.url,
                    )
                }
        }

    suspend fun removePrefetchQueueItem(feedItemId: String) =
        dbRef.transactionWithContext(backgroundDispatcher) {
            dbRef.contentPrefetchQueueQueries.deleteQueueItem(feedItemId)
        }

    suspend fun clearPrefetchQueue() =
        dbRef.transactionWithContext(backgroundDispatcher) {
            dbRef.contentPrefetchQueueQueries.clearQueue()
        }

    suspend fun getFirstUnfetchedItemsBatch(pageSize: Long): List<FeedItemToPrefetch> =
        withContext(backgroundDispatcher) {
            dbRef.feedItemQueries
                .selectFirstUnfetchedItemsBatch(pageSize = pageSize)
                .executeAsList()
                .map { FeedItemToPrefetch(feedItemId = it.url_hash, url = it.url) }
        }

    suspend fun getUnfetchedItems(): List<FeedItemToPrefetch> =
        withContext(backgroundDispatcher) {
            dbRef.feedItemQueries
                .selectUnfetchedItems()
                .executeAsList()
                .map { FeedItemToPrefetch(feedItemId = it.url_hash, url = it.url) }
        }

    suspend fun hasRecoveryProfiles(): Boolean = withContext(backgroundDispatcher) {
        dbRef.feedRecoveryQueries.countProfiles().executeAsOne() > 0
    }

    suspend fun recoveryRecords(epoch: String): List<FeedRecoveryRecord> = withContext(backgroundDispatcher) {
        dbRef.feedRecoveryQueries.selectRecordsForEpoch(epoch).executeAsList().map(::toFeedRecoveryRecord)
    }

    fun recoveryRecordsFlow(epoch: String): Flow<List<FeedRecoveryRecord>> =
        dbRef.feedRecoveryQueries
            .selectRecordsForEpoch(epoch)
            .asFlow()
            .mapToList(backgroundDispatcher)
            .pausedInBackground()
            .map { records -> records.map(::toFeedRecoveryRecord) }

    suspend fun recoveryRecord(epoch: String, sourceId: String): FeedRecoveryRecord? =
        withContext(backgroundDispatcher) {
            dbRef.feedRecoveryQueries.selectRecord(epoch, sourceId).executeAsOneOrNull()?.let(::toFeedRecoveryRecord)
        }

    suspend fun upsertRecoveryRecord(record: FeedRecoveryRecord, commit: (() -> Unit) -> Unit) =
        dbRef.transactionWithContext(backgroundDispatcher) {
            commit {
                dbRef.feedRecoveryQueries.upsertRecord(
                    account_epoch = record.accountEpoch,
                    source_id = record.sourceId,
                    subscription_url = record.subscriptionUrl,
                    effective_url = record.effectiveUrl,
                    origin = record.origin,
                    mode = record.mode,
                    profile_id = record.profileId,
                    status_code = record.statusCode?.toLong(),
                    retry_after = record.retryAfter,
                )
            }
        }

    suspend fun deleteRecoveryRecord(epoch: String, sourceId: String, commit: (() -> Unit) -> Unit) =
        dbRef.transactionWithContext(backgroundDispatcher) {
            commit {
                dbRef.feedRecoveryQueries.deleteRecord(epoch, sourceId)
            }
        }

    /**
     * Replaces the record of ([epoch], [sourceId]) with [record], or deletes it when [record] is null, only if the
     * stored row still equals [expected] (absent when null). Read and write share one transaction.
     * Returns whether the change was applied.
     */
    suspend fun replaceRecoveryRecordIf(
        epoch: String,
        sourceId: String,
        expected: FeedRecoveryRecord?,
        record: FeedRecoveryRecord?,
        commit: (() -> Unit) -> Unit,
    ): Boolean = dbRef.transactionWithContext(backgroundDispatcher) {
        var applied = false
        commit {
            val current = dbRef.feedRecoveryQueries.selectRecord(epoch, sourceId)
                .executeAsOneOrNull()
                ?.let(::toFeedRecoveryRecord)
            if (current != expected) return@commit
            applied = true
            if (record == null) {
                dbRef.feedRecoveryQueries.deleteRecord(epoch, sourceId)
            } else {
                dbRef.feedRecoveryQueries.upsertRecord(
                    account_epoch = record.accountEpoch,
                    source_id = record.sourceId,
                    subscription_url = record.subscriptionUrl,
                    effective_url = record.effectiveUrl,
                    origin = record.origin,
                    mode = record.mode,
                    profile_id = record.profileId,
                    status_code = record.statusCode?.toLong(),
                    retry_after = record.retryAfter,
                )
            }
        }
        applied
    }

    @Suppress("LongParameterList")
    suspend fun commitRecoveredFeed(
        source: FeedSource,
        items: List<FeedItem>,
        operation: RecoveredFeedOperation,
        expectedUrl: String?,
        record: FeedRecoveryRecord,
        cloudSessionId: String?,
        commit: (() -> Unit) -> Unit,
    ) = cloudMutation(commit, suspensionGuardReason = "Saving recovered feed") {
        check(record.sourceId == source.id && record.subscriptionUrl == source.url)
        val profile = dbRef.feedRecoveryQueries.selectProfiles().executeAsList()
            .firstOrNull { it.profile_id == record.profileId }
        check(
            profile != null && !profile.retired && profile.account_epoch == record.accountEpoch &&
                profile.origin == record.origin,
        ) { "Recovery profile changed" }
        val existing = dbRef.feedSourceQueries.selectCloudFieldsById(source.id).executeAsOneOrNull()
        when (operation) {
            RecoveredFeedOperation.Add -> {
                check(
                    existing == null && dbRef.feedSourceQueries.selectFeedUrls().executeAsList().none {
                        it.url == source.url
                    },
                ) { "Recovery source already exists" }
            }
            RecoveredFeedOperation.Edit, RecoveredFeedOperation.Refresh -> {
                check(expectedUrl != null && existing?.url == expectedUrl) { "Recovery source changed" }
                if (existing.url != source.url) {
                    // Stale validators must not be sent to the new URL
                    dbRef.feedSourceCacheInfoQueries.deleteCacheInfo(source.id)
                }
            }
        }
        if (operation != RecoveredFeedOperation.Refresh) {
            writeFeedSource(
                ParsedFeedSource(
                    source.id,
                    source.url,
                    source.title,
                    source.category,
                    source.logoUrl,
                    source.websiteUrl,
                ),
                cloudSessionId,
            )
            dbRef.feedSourcePreferencesQueries.insertPreference(
                source.id,
                source.articleOpenMode,
                source.isHiddenFromTimeline,
                source.isPinned,
                source.isNotificationEnabled,
                source.isHideImagesEnabled,
            )
            dbRef.feedSourcePreferencesQueries.updatePreference(
                feedSourceId = source.id,
                articleOpenMode = source.articleOpenMode,
                isHidden = source.isHiddenFromTimeline,
                isPinned = source.isPinned,
                notificationsEnabled = source.isNotificationEnabled,
                hideImages = source.isHideImagesEnabled,
            )
        }
        if (operation != RecoveredFeedOperation.Edit) {
            check(items.all { it.feedSource.id == source.id })
            writeFeedItems(items)
            dbRef.feedSourceQueries.updateLastSyncTimestamp(
                source.lastSyncTimestamp ?: Clock.System.now().toEpochMilliseconds(),
                source.id,
            )
            dbRef.feedSourceQueries.updateLogoUrl(source.logoUrl, source.id)
            dbRef.feedSourceQueries.updateWebsiteUrl(source.websiteUrl, source.id)
        }
        dbRef.feedRecoveryQueries.deleteStaleRecords()
        dbRef.feedRecoveryQueries.upsertRecord(
            account_epoch = record.accountEpoch,
            source_id = record.sourceId,
            subscription_url = record.subscriptionUrl,
            effective_url = record.effectiveUrl,
            origin = record.origin,
            mode = record.mode,
            profile_id = record.profileId,
            status_code = record.statusCode?.toLong(),
            retry_after = record.retryAfter,
        )
        dbRef.feedRecoveryQueries.approveOriginRecords(
            profileId = record.profileId,
            epoch = record.accountEpoch,
            origin = record.origin,
        )
    }

    suspend fun recoveryProfiles(): List<FeedRecoveryProfile> = withContext(backgroundDispatcher) {
        dbRef.feedRecoveryQueries.selectProfiles().executeAsList().map(::toFeedRecoveryProfile)
    }

    suspend fun activeRecoveryProfile(epoch: String, origin: String): FeedRecoveryProfile? =
        withContext(backgroundDispatcher) {
            dbRef.feedRecoveryQueries
                .selectActiveProfileForOrigin(epoch, origin)
                .executeAsOneOrNull()
                ?.let(::toFeedRecoveryProfile)
        }

    suspend fun insertRecoveryProfile(profile: FeedRecoveryProfile, commit: (() -> Unit) -> Unit) =
        dbRef.transactionWithContext(backgroundDispatcher) {
            commit {
                dbRef.feedRecoveryQueries.insertProfile(
                    profile_id = profile.id,
                    account_epoch = profile.accountEpoch,
                    origin = profile.origin,
                    user_agent = profile.userAgent,
                    engine_version = profile.engineVersion,
                )
            }
        }

    suspend fun retainRecoveryProfileForReader(profileId: String, commit: (() -> Unit) -> Unit) =
        dbRef.transactionWithContext(backgroundDispatcher) {
            commit {
                dbRef.feedRecoveryQueries.setReaderRetained(profileId)
            }
        }

    suspend fun retireRecoveryProfile(profileId: String) =
        dbRef.transactionWithContext(backgroundDispatcher) {
            val epoch = dbRef.feedRecoveryQueries.selectProfiles().executeAsList()
                .firstOrNull { it.profile_id == profileId }
                ?.account_epoch
            if (epoch != null) {
                dbRef.feedRecoveryQueries.selectRecordsForEpoch(epoch).executeAsList()
                    .filter { it.profile_id == profileId }
                    .forEach { dbRef.feedSourceCacheInfoQueries.deleteCacheInfo(it.source_id) }
            }
            dbRef.feedRecoveryQueries.deleteRecordsForProfile(profileId)
            dbRef.feedRecoveryQueries.retireProfile(profileId)
        }

    /** Retires a profile but keeps its records, which go back to needing verification. */
    suspend fun replaceRecoveryProfile(profileId: String) =
        dbRef.transactionWithContext(backgroundDispatcher) {
            val epoch = dbRef.feedRecoveryQueries.selectProfiles().executeAsList()
                .firstOrNull { it.profile_id == profileId }
                ?.account_epoch
            if (epoch != null) {
                dbRef.feedRecoveryQueries.selectRecordsForEpoch(epoch).executeAsList()
                    .filter { it.profile_id == profileId }
                    .forEach { dbRef.feedSourceCacheInfoQueries.deleteCacheInfo(it.source_id) }
            }
            dbRef.feedRecoveryQueries.downgradeRecordsForProfile(profileId)
            dbRef.feedRecoveryQueries.retireProfile(profileId)
        }

    suspend fun retireRecoveryProfilesOfOtherEpochs(epoch: String) =
        dbRef.transactionWithContext(backgroundDispatcher) {
            dbRef.feedRecoveryQueries.retireOtherEpochs(epoch)
            dbRef.feedRecoveryQueries.deleteRecordsOfOtherEpochs(epoch)
        }

    suspend fun retireOrphanRecoveryProfile(profileId: String) =
        dbRef.transactionWithContext(backgroundDispatcher) {
            dbRef.feedRecoveryQueries.retireOrphanProfile(profileId)
        }

    suspend fun deleteRetiredRecoveryProfile(profileId: String) =
        dbRef.transactionWithContext(backgroundDispatcher) {
            dbRef.feedRecoveryQueries.deleteRetiredProfile(profileId)
        }

    private fun toFeedRecoveryRecord(record: Feed_recovery_record) = FeedRecoveryRecord(
        accountEpoch = record.account_epoch,
        sourceId = record.source_id,
        subscriptionUrl = record.subscription_url,
        effectiveUrl = record.effective_url,
        origin = record.origin,
        mode = record.mode,
        profileId = record.profile_id,
        statusCode = record.status_code?.toInt(),
        retryAfter = record.retry_after,
    )

    private fun toFeedRecoveryProfile(profile: Feed_recovery_profile) = FeedRecoveryProfile(
        id = profile.profile_id,
        accountEpoch = profile.account_epoch,
        origin = profile.origin,
        userAgent = profile.user_agent,
        engineVersion = profile.engine_version,
        readerRetained = profile.reader_retained,
        retired = profile.retired,
    )

    companion object {
        internal const val DB_FILE_NAME_WITH_EXTENSION = "FeedFlow.db"
        const val APP_DATABASE_NAME_PROD = "FeedFlowDB"
        const val APP_DATABASE_NAME_DEBUG = "FeedFlowDB-debug"
        private const val KNOWN_IDS_CHUNK_SIZE = 400
        private val SLOW_TRANSACTION = 5.seconds
        private const val SQL_BATCH_SIZE = 500
    }
}

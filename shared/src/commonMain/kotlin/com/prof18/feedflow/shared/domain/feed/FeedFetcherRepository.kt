package com.prof18.feedflow.shared.domain.feed

import co.touchlab.kermit.Logger
import com.prof18.feedflow.core.domain.DateFormatter
import com.prof18.feedflow.core.domain.FeedSourceLogoRetriever
import com.prof18.feedflow.core.model.AutoDeletePeriod
import com.prof18.feedflow.core.model.Failure
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedItem
import com.prof18.feedflow.core.model.FeedRecoveryRecord
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.FeedSourceCacheInfo
import com.prof18.feedflow.core.model.FeedSourceToNotify
import com.prof18.feedflow.core.model.FeedSyncError
import com.prof18.feedflow.core.model.FinishedFeedUpdateStatus
import com.prof18.feedflow.core.model.InProgressFeedUpdateStatus
import com.prof18.feedflow.core.model.NetworkFailure
import com.prof18.feedflow.core.model.NoFeedSourcesStatus
import com.prof18.feedflow.core.model.StartedFeedUpdateStatus
import com.prof18.feedflow.core.model.onErrorSuspend
import com.prof18.feedflow.core.utils.DispatcherProvider
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.database.isDatabaseFailure
import com.prof18.feedflow.feedsync.feedbin.domain.FeedbinRepository
import com.prof18.feedflow.feedsync.greader.domain.GReaderRepository
import com.prof18.feedflow.shared.data.SettingsRepository
import com.prof18.feedflow.shared.domain.contentprefetch.ContentPrefetchRepository
import com.prof18.feedflow.shared.domain.feed.httpcache.FeedHttpCacheStore
import com.prof18.feedflow.shared.domain.feed.httpcache.FeedHttpValidators
import com.prof18.feedflow.shared.domain.feed.httpcache.FeedRefreshScheduler
import com.prof18.feedflow.shared.domain.feed.httpcache.FeedSourceCacheInfoFactory
import com.prof18.feedflow.shared.domain.feedsync.FeedSyncRepository
import com.prof18.feedflow.shared.domain.mappers.RssChannelMapper
import com.prof18.feedflow.shared.domain.network.NetworkConnectivity
import com.prof18.feedflow.shared.domain.recovery.FeedAttempt
import com.prof18.feedflow.shared.domain.recovery.FeedOutcome
import com.prof18.feedflow.shared.domain.recovery.FeedRecoveryRepository
import com.prof18.feedflow.shared.domain.recovery.FeedVerificationRequired
import com.prof18.feedflow.shared.domain.recovery.RecoveryTicket
import com.prof18.feedflow.shared.domain.recovery.RecoveryUpdate
import com.prof18.feedflow.shared.domain.recovery.staleChallengeUpdate
import com.prof18.feedflow.shared.logging.reportDatabaseFailure
import com.prof18.feedflow.shared.presentation.model.DatabaseError
import com.prof18.feedflow.shared.presentation.model.OfflineError
import com.prof18.feedflow.shared.presentation.model.SyncError
import com.prof18.feedflow.shared.utils.getNumberOfConcurrentParsingRequests
import com.prof18.rssparser.exception.HttpException
import com.prof18.rssparser.model.RssChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flatMapMerge
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import com.prof18.feedflow.core.model.DatabaseError as DatabaseErrorCode

class FeedFetcherRepository internal constructor(
    private val dispatcherProvider: DispatcherProvider,
    private val feedStateRepository: FeedStateRepository,
    private val gReaderRepository: GReaderRepository,
    private val feedbinRepository: FeedbinRepository,
    private val databaseHelper: DatabaseHelper,
    private val feedSyncRepository: FeedSyncRepository,
    private val settingsRepository: SettingsRepository,
    private val contentPrefetchRepository: ContentPrefetchRepository,
    private val logger: Logger,
    private val rssChannelMapper: RssChannelMapper,
    private val dateFormatter: DateFormatter,
    private val feedSourceLogoRetriever: FeedSourceLogoRetriever,
    private val feedHttpCacheStore: FeedHttpCacheStore,
    private val feedAttempt: FeedAttempt,
    private val recoveryRepository: FeedRecoveryRepository,
    private val networkConnectivity: NetworkConnectivity,
) {
    private val fetchMutex = Mutex()
    private val feedToUpdate = hashSetOf<String>()
    private var isFeedSyncDone = true

    suspend fun fetchFeeds(
        isFirstLaunch: Boolean = false,
        forceRefresh: Boolean = false,
        publishToFeedList: Boolean = true,
        feedFilter: FeedFilter = FeedFilter.Timeline,
    ) {
        val storedLogoChecks = fetchMutex.withLock {
            withContext(dispatcherProvider.io) {
                feedSourceLogoRetriever.invalidateLookupCaches()
                if (!networkConnectivity.isOnline()) {
                    // Offline is not the sites' fault: fetch nothing, so no feed is marked failed.
                    if (databaseHelper.getFeedSources().isEmpty()) {
                        feedStateRepository.emitUpdateStatus(NoFeedSourcesStatus)
                    } else {
                        feedStateRepository.emitUpdateStatus(FinishedFeedUpdateStatus)
                        if (publishToFeedList) feedStateRepository.emitErrorState(OfflineError)
                    }
                    return@withContext emptyList()
                }
                feedStateRepository.emitUpdateStatus(StartedFeedUpdateStatus)
                try {
                    when {
                        gReaderRepository.isAccountSet() -> {
                            fetchFeedsWithGReader(publishToFeedList)
                            emptyList()
                        }
                        feedbinRepository.isAccountSet() -> {
                            fetchFeedsWithFeedbin(publishToFeedList)
                            emptyList()
                        }
                        else -> {
                            fetchFeedsWithRssParser(
                                isFirstLaunch = isFirstLaunch,
                                forceRefresh = forceRefresh,
                                publishToFeedList = publishToFeedList,
                                feedFilter = feedFilter,
                            )
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    if (!e.isDatabaseFailure()) throw e
                    reportDatabaseFailure("refresh_write", e, logger)
                    feedStateRepository.emitErrorState(DatabaseError(DatabaseErrorCode.SaveFailed))
                    feedStateRepository.emitUpdateStatus(FinishedFeedUpdateStatus)
                    emptyList()
                }
            }
        }
        // Checking a logo waits on its host, up to the request timeout when that never answers, so it
        // runs once the refresh is over and neither the articles nor the next refresh wait for it.
        withContext(dispatcherProvider.io) {
            refreshStoredLogos(storedLogoChecks)
        }
    }

    @Suppress("unused") // Used on iOS
    suspend fun getFeedSourceToNotify(): List<FeedSourceToNotify> =
        databaseHelper.getFeedSourceToNotify()

    @Suppress("unused") // Used on iOS
    suspend fun markItemsAsNotified() =
        databaseHelper.markFeedItemsAsNotified()

    private suspend fun fetchFeedsWithGReader(publishToFeedList: Boolean) {
        val feedSourceUrls = databaseHelper.getFeedSources()
        if (feedSourceUrls.isEmpty()) {
            feedStateRepository.emitUpdateStatus(NoFeedSourcesStatus)
        } else {
            gReaderRepository.sync()
                .onErrorSuspend { failure ->
                    feedStateRepository.emitErrorState(
                        SyncError(
                            errorCode = failure.toGReaderSyncErrorCode(),
                            // Rejected credentials need the user, not another refresh.
                            canRetryRefresh = failure != NetworkFailure.BadToken &&
                                failure != NetworkFailure.Unauthorised,
                        ),
                    )
                }
        }
        // If the sync is skipped quickly, sometimes the loading spinner stays out
        delay(50.milliseconds)
        contentPrefetchRepository.prefetchContent()
        isFeedSyncDone = true
        updateRefreshCount()
        // After fetching new feeds, delete old ones based on user settings
        cleanOldFeeds(publishToFeedList)
        if (publishToFeedList) {
            feedStateRepository.publishFetchedFeeds()
        }
    }

    private suspend fun fetchFeedsWithFeedbin(publishToFeedList: Boolean) {
        val feedSourceUrls = databaseHelper.getFeedSources()
        if (feedSourceUrls.isEmpty()) {
            feedStateRepository.emitUpdateStatus(NoFeedSourcesStatus)
        } else {
            feedbinRepository.sync()
                .onErrorSuspend { failure ->
                    feedStateRepository.emitErrorState(
                        SyncError(
                            errorCode = FeedSyncError.SyncFeedsFailed,
                            canRetryRefresh = failure != NetworkFailure.Unauthorised,
                        ),
                    )
                }
        }
        // If the sync is skipped quickly, sometimes the loading spinner stays out
        delay(50.milliseconds)
        isFeedSyncDone = true
        updateRefreshCount()
        // After fetching new feeds, delete old ones based on user settings
        cleanOldFeeds(publishToFeedList)
        if (publishToFeedList) {
            feedStateRepository.publishFetchedFeeds()
        }
    }

    private suspend fun fetchFeedsWithRssParser(
        isFirstLaunch: Boolean = false,
        forceRefresh: Boolean = false,
        publishToFeedList: Boolean,
        feedFilter: FeedFilter,
    ): List<StoredLogoCheck> {
        feedSyncRepository.syncFeedSources()

        val allFeedSources = databaseHelper.getFeedSources()
        if (allFeedSources.isEmpty()) {
            feedStateRepository.emitUpdateStatus(NoFeedSourcesStatus)
            return emptyList()
        }

        val feedSourceUrls = allFeedSources.scopedTo(feedFilter)
        feedToUpdate.clear()
        feedToUpdate.addAll(feedSourceUrls.map { it.url })

        if (!isFirstLaunch && publishToFeedList) {
            feedStateRepository.publishFetchedFeeds()
        }
        feedStateRepository.emitUpdateStatus(
            InProgressFeedUpdateStatus(
                refreshedFeedCount = 0,
                totalFeedCount = feedSourceUrls.size,
            ),
        )

        isFeedSyncDone = false
        val storedLogoChecks = parseFeeds(
            feedSourceUrls = feedSourceUrls,
            forceRefresh = forceRefresh,
        )

        feedSyncRepository.syncFeedItems()
        // If the sync is skipped quickly, sometimes the loading spinner stays out
        delay(50.milliseconds)
        contentPrefetchRepository.prefetchContent()
        isFeedSyncDone = true
        // After fetching new feeds, delete old ones based on user settings
        cleanOldFeeds(publishToFeedList)
        updateRefreshCount()
        if (publishToFeedList) {
            feedStateRepository.publishFetchedFeeds()
        }
        return storedLogoChecks
    }

    private fun updateRefreshCount() {
        val oldUpdate = feedStateRepository.updateState.value
        val refreshedFeedCount = oldUpdate.refreshedFeedCount + 1
        val totalFeedCount = oldUpdate.totalFeedCount

        if (feedToUpdate.isEmpty() && isFeedSyncDone) {
            feedStateRepository.emitUpdateStatus(
                FinishedFeedUpdateStatus,
            )
        } else {
            feedStateRepository.emitUpdateStatus(
                InProgressFeedUpdateStatus(
                    refreshedFeedCount = refreshedFeedCount.coerceAtMost(totalFeedCount),
                    totalFeedCount = totalFeedCount,
                ),
            )
        }
    }

    private suspend fun cleanOldFeeds(publishToFeedList: Boolean) {
        val deletePeriod = settingsRepository.getAutoDeletePeriod()
        if (deletePeriod == AutoDeletePeriod.DISABLED) {
            return
        }

        val threshold = when (deletePeriod) {
            AutoDeletePeriod.DISABLED -> return
            AutoDeletePeriod.ONE_DAY -> Clock.System.now().minus(1.days).toEpochMilliseconds()
            AutoDeletePeriod.ONE_WEEK -> Clock.System.now().minus(7.days).toEpochMilliseconds()
            AutoDeletePeriod.TWO_WEEKS -> Clock.System.now().minus(14.days).toEpochMilliseconds()
            AutoDeletePeriod.ONE_MONTH -> Clock.System.now().minus(30.days).toEpochMilliseconds()
        }

        val currentFilter = feedStateRepository.currentFeedFilter.value
        val oldFeedIds = databaseHelper.getOldFeedItem(timeThreshold = threshold, feedFilter = currentFilter)
        databaseHelper.deleteOldFeedItems(timeThreshold = threshold, feedFilter = currentFilter)
        feedSyncRepository.deleteFeedItems(oldFeedIds)
        databaseHelper.cleanupOldDeletedItems()
        if (publishToFeedList) {
            feedStateRepository.publishFetchedFeeds()
        }
    }

    private fun shouldRefreshFeed(
        feedSource: FeedSource,
        cacheInfo: FeedSourceCacheInfo?,
        currentTime: Long,
        forceRefresh: Boolean,
    ): Boolean {
        val backoffTimestamp = cacheInfo?.backoffTimestamp
        if (backoffTimestamp != null && currentTime < backoffTimestamp) {
            logger.d {
                val minutes = (backoffTimestamp - currentTime).milliseconds.inWholeMinutes
                "Skipping ${feedSource.url}: Retry-After backoff active for another $minutes min"
            }
            return false
        }

        // A failed feed stays due, so the next normal refresh can clear its warning.
        if (feedSource.fetchFailed) {
            return true
        }

        // A user-initiated refresh revalidates every feed (conditional GET, usually a 304),
        // like a browser reload; only the Retry-After backoff above can veto it.
        if (forceRefresh) {
            return true
        }

        val nextFetchTimestamp = cacheInfo?.nextFetchTimestamp
        if (nextFetchTimestamp != null) {
            val shouldRefresh = currentTime >= nextFetchTimestamp
            if (!shouldRefresh) {
                logger.d {
                    val minutes = (nextFetchTimestamp - currentTime).milliseconds.inWholeMinutes
                    "Skipping ${feedSource.url}: refresh window expires in $minutes min"
                }
            }
            return shouldRefresh
        }

        val lastSyncTimestamp = feedSource.lastSyncTimestamp ?: return true
        return (currentTime - lastSyncTimestamp).milliseconds >= FeedRefreshScheduler.MIN_INTERVAL
    }

    private sealed interface FeedFetchResult {
        val feedSource: FeedSource
        val recoveryUpdate: RecoveryUpdate?

        data class Success(
            override val feedSource: FeedSource,
            val feedItems: List<FeedItem>,
            val storedLogoCheck: StoredLogoCheck?,
            override val recoveryUpdate: RecoveryUpdate? = null,
        ) : FeedFetchResult

        data class NotModified(
            override val feedSource: FeedSource,
            val storedLogoCheck: StoredLogoCheck?,
            override val recoveryUpdate: RecoveryUpdate? = null,
        ) : FeedFetchResult

        data class Failure(
            override val feedSource: FeedSource,
            override val recoveryUpdate: RecoveryUpdate? = null,
        ) : FeedFetchResult
    }

    private fun seedFeedTiers(
        feedSources: List<FeedSource>,
        cacheInfoById: Map<String, FeedSourceCacheInfo>,
    ) {
        feedHttpCacheStore.seedTiers(
            feedSources.mapNotNull { source ->
                cacheInfoById[source.id]?.userAgentTier?.let { source.url to it }
            }.toMap(),
        )
    }

    @Suppress("LongMethod")
    private suspend fun parseFeeds(
        feedSourceUrls: List<FeedSource>,
        forceRefresh: Boolean,
    ): List<StoredLogoCheck> {
        // Articles are saved in batches while the refresh runs. Holding every parsed article of a
        // large subscription list until the end exhausts the heap on Android (hundreds of feeds
        // times their back-catalogue, each with its full content).
        val pendingFeedItems = mutableListOf<FeedItem>()
        // Every source that fetched successfully (with or without new items, including 304s).
        // Used to clear the fetch-failed flag and refresh the last-sync timestamp.
        val pendingSyncedFeedSourceIds = mutableListOf<String>()
        val pendingCacheInfo = mutableListOf<FeedSourceCacheInfo>()
        val storedLogoChecks = mutableListOf<StoredLogoCheck>()

        val ticket = recoveryRepository.issueTicket()
        val recoveryRecords = recoveryRepository.records(ticket.accountEpoch)

        val currentTime = dateFormatter.currentTimeMillis()
        val cacheInfoById = databaseHelper.getFeedSourcesCacheInfo().associateBy { it.feedSourceId }
        seedFeedTiers(feedSourceUrls, cacheInfoById)
        feedHttpCacheStore.seedValidators(
            feedSourceUrls.mapNotNull { feedSource ->
                val cacheInfo = cacheInfoById[feedSource.id] ?: return@mapNotNull null
                if (cacheInfo.etag == null && cacheInfo.lastModified == null) {
                    null
                } else if (!FeedRefreshScheduler.shouldUseValidators(
                        now = currentTime,
                        validatorsTimestamp = cacheInfo.validatorsTimestamp,
                    )
                ) {
                    logger.d { "Dropping stale conditional GET validators for ${feedSource.url}" }
                    null
                } else {
                    feedSource.url to FeedHttpValidators(
                        etag = cacheInfo.etag,
                        lastModified = cacheInfo.lastModified,
                    )
                }
            }.toMap(),
        )

        feedSourceUrls
            .mapNotNull { feedSource ->
                val shouldRefresh = shouldRefreshFeed(
                    feedSource = feedSource,
                    cacheInfo = cacheInfoById[feedSource.id],
                    currentTime = currentTime,
                    forceRefresh = forceRefresh,
                )
                if (shouldRefresh) {
                    feedSource
                } else {
                    logger.d { "Refresh window not expired, skipping: ${feedSource.url}" }
                    feedToUpdate.remove(feedSource.url)
                    updateRefreshCount()
                    null
                }
            }
            .asFlow()
            .flatMapMerge(concurrency = getNumberOfConcurrentParsingRequests()) { feedSource ->
                suspend {
                    fetchFeed(
                        feedSource = feedSource,
                        record = recoveryRecords[feedSource.id]?.takeIf { it.subscriptionUrl == feedSource.url },
                    )
                }.asFlow()
            }
            .collect { result ->
                feedToUpdate.remove(result.feedSource.url)
                updateRefreshCount()
                val cacheInfo = buildUpdatedCacheInfo(
                    result = result,
                    previousCacheInfo = cacheInfoById[result.feedSource.id],
                )
                when (result) {
                    is FeedFetchResult.Success -> {
                        logger.d { "Collected ${result.feedItems.size} items" }
                        pendingFeedItems.addAll(result.feedItems)
                        result.storedLogoCheck?.let(storedLogoChecks::add)
                        pendingSyncedFeedSourceIds.add(result.feedSource.id)
                        pendingCacheInfo.add(cacheInfo)
                    }

                    is FeedFetchResult.NotModified -> {
                        result.storedLogoCheck?.let(storedLogoChecks::add)
                        pendingSyncedFeedSourceIds.add(result.feedSource.id)
                        pendingCacheInfo.add(cacheInfo)
                    }

                    is FeedFetchResult.Failure -> {
                        // Preserve backoff if another source is cancelled before the article batch is saved.
                        databaseHelper.updateFeedSourcesCacheInfo(listOf(cacheInfo))
                    }
                }
                result.recoveryUpdate?.let { applyRecoveryUpdate(it, ticket) }
                if (pendingFeedItems.size >= FEED_ITEM_PERSIST_BATCH_SIZE) {
                    persistRefreshBatch(pendingFeedItems, pendingSyncedFeedSourceIds, pendingCacheInfo)
                }
            }

        persistRefreshBatch(pendingFeedItems, pendingSyncedFeedSourceIds, pendingCacheInfo)
        return storedLogoChecks
    }

    /**
     * Writes one batch and empties the buffers, so a refresh never retains more than
     * [FEED_ITEM_PERSIST_BATCH_SIZE] articles at a time.
     *
     * The timestamps also clear the fetch-failed flag, and the cache info keeps the HTTP validators
     * for sources that returned no new items (an empty or unchanged feed), so a batch with no
     * articles is still worth writing.
     */
    private suspend fun persistRefreshBatch(
        feedItems: MutableList<FeedItem>,
        syncedFeedSourceIds: MutableList<String>,
        updatedCacheInfo: MutableList<FeedSourceCacheInfo>,
    ) {
        if (feedItems.isEmpty() && syncedFeedSourceIds.isEmpty() && updatedCacheInfo.isEmpty()) {
            return
        }
        logger.d { "Saving ${feedItems.size} items into database" }
        try {
            databaseHelper.persistFeedRefresh(
                feedItems = feedItems,
                syncedFeedSourceIds = syncedFeedSourceIds,
                lastSyncTimestamp = dateFormatter.currentTimeMillis(),
                updatedCacheInfo = updatedCacheInfo,
                markFirstSyncItemsAsNotified = true,
            )
        } catch (e: CancellationException) {
            // A cancelled refresh must stop collecting instead of running on to the next batch.
            throw e
        } catch (e: Throwable) {
            if (e.isDatabaseFailure()) throw e
            logger.d(e) { "Failed to insert feed items into database" }
        }
        feedItems.clear()
        syncedFeedSourceIds.clear()
        updatedCacheInfo.clear()
    }

    private suspend fun fetchFeed(feedSource: FeedSource, record: FeedRecoveryRecord?): FeedFetchResult {
        logger.d { "-> Getting ${feedSource.url}" }
        return try {
            val outcome = withTimeout(1.minutes) {
                feedAttempt.run(feedSource, record)
            }
            val fetched = when (outcome) {
                is FeedOutcome.Fetched -> outcome
                is FeedOutcome.NotModified -> {
                    logger.d { "Feed not modified, skipping parsing: ${feedSource.url}" }
                    return FeedFetchResult.NotModified(
                        feedSource = feedSource,
                        storedLogoCheck = resolveMissingLogoOrCheckLater(feedSource, rssChannel = null),
                        recoveryUpdate = clearedRecord(feedSource, record, outcome.viaSession),
                    )
                }
                is FeedOutcome.Challenged -> return handleFetchError(
                    feedSource = feedSource,
                    error = FeedVerificationRequired(outcome.challenge),
                    recoveryUpdate = RecoveryUpdate.RecordChallenge(feedSource, outcome.challenge, record),
                )
                is FeedOutcome.Failed -> return handleFetchError(
                    feedSource = feedSource,
                    error = outcome.error,
                    recoveryUpdate = outcome.staleChallengeUpdate(feedSource, record),
                )
            }
            val rssChannel = fetched.channel
            logger.d { "<- Got back ${rssChannel.title}" }
            val storedLogoCheck = resolveMissingLogoOrCheckLater(feedSource, rssChannel)
            if (feedSource.websiteUrl == null) {
                databaseHelper.updateFeedSourceWebsiteUrl(
                    feedSourceId = feedSource.id,
                    websiteUrl = rssChannel.link,
                )
            }
            FeedFetchResult.Success(
                feedSource = feedSource,
                feedItems = rssChannelMapper.getFeedItems(
                    rssChannel = rssChannel,
                    feedSource = feedSource,
                ),
                storedLogoCheck = storedLogoCheck,
                recoveryUpdate = clearedRecord(
                    feedSource = feedSource,
                    record = record,
                    viaSession = fetched.viaSession,
                ),
            )
        } catch (e: Throwable) {
            // No cancellation rethrow here: the withTimeout above must stay a per-feed failure.
            if (e.isDatabaseFailure()) throw e
            handleFetchError(
                feedSource = feedSource,
                error = e,
            )
        }
    }

    /** Resolves a missing logo now, and hands back the check that a stored one needs after the refresh. */
    private suspend fun resolveMissingLogoOrCheckLater(
        feedSource: FeedSource,
        rssChannel: RssChannel?,
    ): StoredLogoCheck? {
        val storedLogoUrl = feedSource.logoUrl
        if (storedLogoUrl != null) {
            return StoredLogoCheck(
                feedSource = feedSource,
                storedLogoUrl = storedLogoUrl,
                // Without the articles, which would otherwise stay in memory for the whole refresh.
                rssChannel = rssChannel?.copy(items = emptyList()),
            )
        }
        val logoUrl = resolveLogoUrl(feedSource, rssChannel)
        if (logoUrl != null) {
            databaseHelper.updateFeedSourceLogoUrl(feedSourceId = feedSource.id, logoUrl = logoUrl)
        }
        return null
    }

    private suspend fun refreshStoredLogos(checks: List<StoredLogoCheck>) {
        checks.asFlow()
            .flatMapMerge(concurrency = getNumberOfConcurrentParsingRequests()) { check ->
                suspend { refreshStoredLogo(check) }.asFlow()
            }
            .collect()
    }

    /**
     * Replaces a logo that stopped resolving: a site that puts a build hash in the favicon path
     * breaks every stored URL when it deploys.
     */
    private suspend fun refreshStoredLogo(check: StoredLogoCheck) {
        val (feedSource, storedLogoUrl, rssChannel) = check
        try {
            if (feedSourceLogoRetriever.isStoredLogoStillAvailable(storedLogoUrl)) {
                return
            }
            var logoUrl = resolveLogoUrl(feedSource, rssChannel)
            if (rssChannel != null && logoUrl == storedLogoUrl) {
                // The channel <image> wins over the website, so when that is the URL that rotted,
                // re-resolving hands back the same dead link and only the website can heal it.
                logoUrl = feedSourceLogoRetriever.getFeedSourceLogoUrl(rssChannel.link ?: feedSource.url)
            }
            if (logoUrl != storedLogoUrl) {
                databaseHelper.updateFeedSourceLogoUrl(feedSourceId = feedSource.id, logoUrl = logoUrl)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            if (e.isDatabaseFailure()) {
                reportDatabaseFailure("refresh_logo_write", e, logger)
            } else {
                logger.d(e) { "Unable to refresh the logo of ${feedSource.url}" }
            }
        }
    }

    /** A feed that answered 304 has no channel, so its logo comes from the website. */
    private suspend fun resolveLogoUrl(feedSource: FeedSource, rssChannel: RssChannel?): String? =
        if (rssChannel != null) {
            feedSourceLogoRetriever.getFeedSourceLogoUrl(rssChannel, feedUrl = feedSource.url)
        } else {
            feedSourceLogoRetriever.getFeedSourceLogoUrl(feedSource.websiteUrl ?: feedSource.url)
        }

    private suspend fun handleFetchError(
        feedSource: FeedSource,
        error: Throwable,
        recoveryUpdate: RecoveryUpdate? = null,
    ): FeedFetchResult {
        if ((error as? HttpException)?.code == HTTP_NOT_MODIFIED) {
            logger.d { "Feed not modified, skipping parsing: ${feedSource.url}" }
            return FeedFetchResult.NotModified(
                feedSource = feedSource,
                storedLogoCheck = resolveMissingLogoOrCheckLater(feedSource, rssChannel = null),
            )
        }
        logger.d { "Error, skip: ${feedSource.url}}. Error: $error" }
        // Mark failure flag on error; surfaced as a per-feed indicator instead of a toast.
        databaseHelper.setFeedFetchFailed(feedSource.id, true)
        return FeedFetchResult.Failure(feedSource, recoveryUpdate)
    }

    private fun clearedRecord(
        feedSource: FeedSource,
        record: FeedRecoveryRecord?,
        viaSession: Boolean,
    ): RecoveryUpdate? =
        if (record != null && !viaSession) RecoveryUpdate.ClearRecord(feedSource, record) else null

    private suspend fun applyRecoveryUpdate(update: RecoveryUpdate, ticket: RecoveryTicket) {
        try {
            recoveryRepository.apply(update, ticket)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.d(e) { "Recovery update skipped" }
        }
    }

    private fun buildUpdatedCacheInfo(
        result: FeedFetchResult,
        previousCacheInfo: FeedSourceCacheInfo?,
    ): FeedSourceCacheInfo = FeedSourceCacheInfoFactory.create(
        store = feedHttpCacheStore,
        feedSourceId = result.feedSource.id,
        feedUrl = result.feedSource.url,
        fetchSucceeded = result !is FeedFetchResult.Failure,
        refreshValidatorsTimestamp = result is FeedFetchResult.Success,
        previousCacheInfo = previousCacheInfo,
        now = dateFormatter.currentTimeMillis(),
        logger = logger,
    )

    private companion object {
        const val HTTP_NOT_MODIFIED = 304

        /** Caps how many parsed articles a refresh keeps in memory before writing them out. */
        const val FEED_ITEM_PERSIST_BATCH_SIZE = 500
    }
}

private data class StoredLogoCheck(
    val feedSource: FeedSource,
    val storedLogoUrl: String,
    val rssChannel: RssChannel?,
)

private fun Failure.toGReaderSyncErrorCode(): FeedSyncError =
    when (this) {
        NetworkFailure.BadToken -> FeedSyncError.GReaderBadToken
        else -> FeedSyncError.SyncFeedsFailed
    }

private fun List<FeedSource>.scopedTo(feedFilter: FeedFilter): List<FeedSource> =
    when (feedFilter) {
        is FeedFilter.Source -> filter { it.id == feedFilter.feedSource.id }
        is FeedFilter.Category -> filter { it.category?.id == feedFilter.feedCategory.id }
        FeedFilter.Uncategorized -> filter { it.category == null }
        FeedFilter.Timeline, FeedFilter.Read, FeedFilter.Bookmarks -> this
    }

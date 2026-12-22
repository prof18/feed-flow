package com.prof18.feedflow.shared.domain.feed

import co.touchlab.kermit.Logger
import co.touchlab.skie.configuration.annotations.SuspendInterop
import com.prof18.feedflow.core.domain.DateFormatter
import com.prof18.feedflow.core.model.FeedRecoveryRecord
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.FeedSourceCacheInfo
import com.prof18.feedflow.core.model.FeedSourceToNotify
import com.prof18.feedflow.core.model.FinishedFeedUpdateStatus
import com.prof18.feedflow.core.model.RecoveryMode
import com.prof18.feedflow.core.model.StartedFeedUpdateStatus
import com.prof18.feedflow.core.utils.DispatcherProvider
import com.prof18.feedflow.core.utils.withSuspensionGuard
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.feedsync.feedbin.domain.FeedbinRepository
import com.prof18.feedflow.feedsync.greader.domain.GReaderRepository
import com.prof18.feedflow.shared.domain.feed.httpcache.FeedHttpCacheStore
import com.prof18.feedflow.shared.domain.feed.httpcache.FeedHttpValidators
import com.prof18.feedflow.shared.domain.feed.httpcache.FeedRefreshScheduler
import com.prof18.feedflow.shared.domain.feed.httpcache.FeedSourceCacheInfoFactory
import com.prof18.feedflow.shared.domain.feedsync.FeedSyncRepository
import com.prof18.feedflow.shared.domain.mappers.RssChannelMapper
import com.prof18.feedflow.shared.domain.recovery.FeedAttempt
import com.prof18.feedflow.shared.domain.recovery.FeedOutcome
import com.prof18.feedflow.shared.domain.recovery.FeedRecoveryRepository
import com.prof18.feedflow.shared.domain.recovery.RecoveryTicket
import com.prof18.feedflow.shared.domain.recovery.RecoveryUpdate
import com.prof18.feedflow.shared.domain.recovery.staleChallengeUpdate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/**
 * Serial version of FeedFetcherRepository that processes feeds one at a time
 * to reduce resource usage during background processing on iOS. Feeds that need a verified
 * website's session are left for the foreground fetch.
 */
class SerialFeedFetcherRepository internal constructor(
    private val dispatcherProvider: DispatcherProvider,
    private val feedStateRepository: FeedStateRepository,
    private val gReaderRepository: GReaderRepository,
    private val feedbinRepository: FeedbinRepository,
    private val databaseHelper: DatabaseHelper,
    private val feedSyncRepository: FeedSyncRepository,
    private val logger: Logger,
    private val rssChannelMapper: RssChannelMapper,
    private val dateFormatter: DateFormatter,
    private val feedHttpCacheStore: FeedHttpCacheStore,
    private val feedAttempt: FeedAttempt,
    private val recoveryRepository: FeedRecoveryRepository,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) {
    @Suppress("unused") // Used on iOS
    @Throws(Exception::class)
    suspend fun getFeedSourceToNotify(): List<FeedSourceToNotify> =
        databaseHelper.getFeedSourceToNotify()

    @Suppress("unused") // Used on iOS
    @Throws(Exception::class)
    suspend fun markItemsAsNotified() =
        databaseHelper.markFeedItemsAsNotified()

    // Without @Throws, any exception other than a cancellation terminates the app on iOS instead of
    // reaching the background task handler's catch.
    @SuspendInterop.Enabled
    @Throws(Exception::class)
    suspend fun fetchFeeds(forceRefresh: Boolean = false) {
        return withContext(dispatcherProvider.io) {
            withSuspensionGuard("FeedFlow serial feed fetch") {
                feedStateRepository.emitUpdateStatus(StartedFeedUpdateStatus)
                when {
                    gReaderRepository.isAccountSet() -> {
                        fetchFeedsWithGReader()
                    }
                    feedbinRepository.isAccountSet() -> {
                        fetchFeedsWithFeedbin()
                    }
                    else -> {
                        fetchFeedsWithRssParser(forceRefresh = forceRefresh)
                    }
                }
            }
        }
    }

    /**
     * The short iOS background refresh. Feedbin accounts sync as usual. Local feeds skip the cloud
     * backup sync (Dropbox, Google Drive, iCloud), which the long background task does. Once
     * [timeBudgetMillis] is used up, local feeds stop starting new feeds and FreshRSS, Miniflux and
     * BazQux stop downloading articles, so the caller still has time to post notifications; what is
     * left stays due for the next refresh.
     */
    @SuspendInterop.Enabled
    @Throws(Exception::class)
    suspend fun refreshFeedsQuickly(timeBudgetMillis: Long) {
        val startMark = timeSource.markNow()
        return withContext(dispatcherProvider.io) {
            withSuspensionGuard("FeedFlow quick feed refresh") {
                feedStateRepository.emitUpdateStatus(StartedFeedUpdateStatus)
                val isBudgetUsedUp = {
                    val isUsedUp = startMark.elapsedNow().inWholeMilliseconds >= timeBudgetMillis
                    if (isUsedUp) logger.d { "Time budget used up, leaving the rest for the next refresh" }
                    isUsedUp
                }
                when {
                    gReaderRepository.isAccountSet() -> fetchFeedsWithGReader(isBudgetUsedUp)
                    feedbinRepository.isAccountSet() -> fetchFeedsWithFeedbin()
                    else -> {
                        parseFeedsSerially(
                            feedSourceUrls = databaseHelper.getFeedSources(),
                            forceRefresh = false,
                            isBudgetUsedUp = isBudgetUsedUp,
                        )
                        feedStateRepository.publishFetchedFeeds()
                        feedStateRepository.emitUpdateStatus(FinishedFeedUpdateStatus)
                    }
                }
            }
        }
    }

    private suspend fun fetchFeedsWithGReader(isBudgetUsedUp: () -> Boolean = { false }) {
        gReaderRepository.sync(isBudgetUsedUp)
        feedStateRepository.publishFetchedFeeds()
        feedStateRepository.emitUpdateStatus(FinishedFeedUpdateStatus)
    }

    private suspend fun fetchFeedsWithFeedbin() {
        feedbinRepository.sync()
        feedStateRepository.publishFetchedFeeds()
        feedStateRepository.emitUpdateStatus(FinishedFeedUpdateStatus)
    }

    private suspend fun fetchFeedsWithRssParser(forceRefresh: Boolean) {
        feedSyncRepository.syncFeedSources()

        val feedSourceUrls = databaseHelper.getFeedSources()
        parseFeedsSerially(feedSourceUrls = feedSourceUrls, forceRefresh = forceRefresh)
        feedSyncRepository.syncFeedItems()
        feedStateRepository.publishFetchedFeeds()
        feedStateRepository.emitUpdateStatus(FinishedFeedUpdateStatus)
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

    private suspend fun parseFeedsSerially(
        feedSourceUrls: List<FeedSource>,
        forceRefresh: Boolean,
        isBudgetUsedUp: () -> Boolean = { false },
    ) {
        val ticket = recoveryRepository.issueTicket()
        val recoveryRecords = recoveryRepository.records(ticket.accountEpoch)

        val currentTime = dateFormatter.currentTimeMillis()
        val cacheInfoById = databaseHelper.getFeedSourcesCacheInfo().associateBy { it.feedSourceId }
        feedHttpCacheStore.seedTiers(
            feedSourceUrls.mapNotNull { source ->
                cacheInfoById[source.id]?.userAgentTier?.let { source.url to it }
            }.toMap(),
        )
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

        val feedsToProcess = feedSourceUrls.mapNotNull { feedSource ->
            if (needsWebsiteSession(recoveryRecords[feedSource.id], feedSource)) {
                logger.d { "Skipping ${feedSource.url}: it needs the website session, left for the foreground" }
                return@mapNotNull null
            }
            val shouldRefresh = shouldRefreshFeed(
                feedSource = feedSource,
                cacheInfo = cacheInfoById[feedSource.id],
                currentTime = currentTime,
                forceRefresh = forceRefresh,
            )
            if (shouldRefresh) {
                feedSource
            } else {
                null
            }
        }

        // Process feeds one at a time
        // A lazy sequence so the budget is checked before each feed starts
        for (feedSource in feedsToProcess.asSequence().takeWhile { !isBudgetUsedUp() }) {
            logger.d { "-> Getting ${feedSource.url}" }
            val record = recoveryRecords[feedSource.id]?.takeIf { it.subscriptionUrl == feedSource.url }
            var fetchSucceeded = false
            var receivedFullResponse = false
            var recoveryUpdate: RecoveryUpdate? = null
            try {
                when (val outcome = feedAttempt.run(feedSource, record)) {
                    is FeedOutcome.Fetched -> {
                        fetchSucceeded = true
                        receivedFullResponse = true
                        recoveryUpdate = clearedRecord(feedSource, record, outcome.viaSession)
                        val feedItems = rssChannelMapper.getFeedItems(
                            rssChannel = outcome.channel,
                            feedSource = feedSource,
                        )

                        databaseHelper.insertFeedItems(
                            feedItems = feedItems,
                            lastSyncTimestamp = dateFormatter.currentTimeMillis(),
                            markFirstSyncItemsAsNotified = true,
                        )
                    }

                    is FeedOutcome.NotModified -> {
                        logger.d { "Feed not modified, skipping parsing: ${feedSource.url}" }
                        fetchSucceeded = true
                        recoveryUpdate = clearedRecord(feedSource, record, outcome.viaSession)
                        databaseHelper.updateLastSyncTimestamps(
                            feedSourceIds = listOf(feedSource.id),
                            lastSyncTimestamp = dateFormatter.currentTimeMillis(),
                        )
                    }

                    is FeedOutcome.Challenged -> {
                        logger.d { "Error, skip: ${feedSource.url}. Error: website verification required" }
                        recoveryUpdate = RecoveryUpdate.RecordChallenge(feedSource, outcome.challenge, record)
                    }

                    is FeedOutcome.Failed -> {
                        logger.d { "Error, skip: ${feedSource.url}. Error: ${outcome.error}" }
                        recoveryUpdate = outcome.staleChallengeUpdate(feedSource, record)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                logger.d { "Error, skip: ${feedSource.url}. Error: $e" }
            }
            databaseHelper.updateFeedSourcesCacheInfo(
                listOf(
                    FeedSourceCacheInfoFactory.create(
                        store = feedHttpCacheStore,
                        feedSourceId = feedSource.id,
                        feedUrl = feedSource.url,
                        fetchSucceeded = fetchSucceeded,
                        refreshValidatorsTimestamp = receivedFullResponse,
                        previousCacheInfo = cacheInfoById[feedSource.id],
                        now = dateFormatter.currentTimeMillis(),
                        logger = logger,
                    ),
                ),
            )
            recoveryUpdate?.let { applyRecoveryUpdate(it, ticket) }
        }
    }

    // A verified website's clearance cookie lives in its WebKit data store, so refreshing the feed
    // would start WebKit in a background launch, and the short-lived cookie has usually expired by
    // then anyway. The feed refreshes the next time the app is open, where a challenge can be solved.
    private fun needsWebsiteSession(record: FeedRecoveryRecord?, feedSource: FeedSource): Boolean =
        record?.mode == RecoveryMode.SessionApproved && record.subscriptionUrl == feedSource.url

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
}

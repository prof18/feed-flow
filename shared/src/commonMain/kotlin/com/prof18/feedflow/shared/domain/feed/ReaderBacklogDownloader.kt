package com.prof18.feedflow.shared.domain.feed

import co.touchlab.kermit.Logger
import com.prof18.feedflow.core.model.DownloadingOlderArticlesStatus
import com.prof18.feedflow.core.model.Failure
import com.prof18.feedflow.core.model.FeedSyncError
import com.prof18.feedflow.core.model.NetworkFailure
import com.prof18.feedflow.core.model.fold
import com.prof18.feedflow.core.utils.LiveQueryGate
import com.prof18.feedflow.database.isDatabaseFailure
import com.prof18.feedflow.feedsync.greader.domain.GReaderRepository
import com.prof18.feedflow.feedsync.greader.domain.GReaderSyncOutcome
import com.prof18.feedflow.shared.logging.reportDatabaseFailure
import com.prof18.feedflow.shared.presentation.model.DatabaseError
import com.prof18.feedflow.shared.presentation.model.SyncError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.prof18.feedflow.core.model.DatabaseError as DatabaseErrorCode

/**
 * Downloads what the first batch of a FreshRSS, Miniflux or BazQux sync left behind, by repeating the
 * sync until nothing is missing. It runs in [scope], so it outlives the refresh or the sign-in screen
 * that started it. While the iOS app is in the background, [liveQueryGate] is paused and it waits.
 */
class ReaderBacklogDownloader internal constructor(
    private val gReaderRepository: GReaderRepository,
    private val feedStateRepository: FeedStateRepository,
    private val autoDeleteCleaner: AutoDeleteCleaner,
    private val liveQueryGate: LiveQueryGate,
    private val scope: CoroutineScope,
    private val logger: Logger,
) {
    private val startMutex = Mutex()
    private var job: Job? = null

    /** Replaces a running download: [firstBatch] is the newer count, and can belong to another account. */
    suspend fun start(firstBatch: GReaderSyncOutcome, publishToFeedList: Boolean = true) {
        if (firstBatch.remaining == 0) return
        startMutex.withLock {
            val previous = job
            job = scope.launch {
                previous?.cancelAndJoin()
                try {
                    downloadBacklog(firstBatch, publishToFeedList)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    if (!e.isDatabaseFailure()) throw e
                    reportDatabaseFailure("backlog_write", e, logger)
                    feedStateRepository.emitErrorState(DatabaseError(DatabaseErrorCode.SaveFailed))
                } finally {
                    feedStateRepository.finishBacklogStatus()
                }
            }
        }
    }

    private suspend fun downloadBacklog(firstBatch: GReaderSyncOutcome, publishToFeedList: Boolean) {
        val total = firstBatch.downloaded + firstBatch.remaining
        var last: GReaderSyncOutcome? = firstBatch
        while (last != null && last.remaining > 0 && !isPastAutoDelete(last) && gReaderRepository.isAccountSet()) {
            feedStateRepository.emitBacklogStatus(
                DownloadingOlderArticlesStatus(
                    downloadedCount = (total - last.remaining).coerceAtLeast(0),
                    totalCount = total,
                ),
            )
            val remainingBefore = last.remaining
            // Without progress it would never end: FreshRSS sends empty answers when its database fails.
            // Nothing requested at all only means that the app went to the background.
            last = syncNextBatch()?.takeUnless { it.downloaded > 0 && it.remaining >= remainingBefore }
            // Older articles go below the ones on screen, so only an empty list needs them right away.
            if (publishToFeedList && feedStateRepository.feedState.value.isEmpty()) {
                feedStateRepository.publishFetchedFeeds()
            }
        }
        if (!gReaderRepository.isAccountSet()) return
        autoDeleteCleaner.cleanOldFeeds(publishToFeedList)
        if (publishToFeedList) {
            feedStateRepository.publishFetchedFeeds()
        }
    }

    private suspend fun syncNextBatch(): GReaderSyncOutcome? {
        while (true) {
            liveQueryGate.awaitOpen()
            val pausesBefore = liveQueryGate.pauseCount
            gReaderRepository.sync(isBudgetUsedUp = { liveQueryGate.isPaused }).fold(
                onSuccess = { return it },
                onFailure = { failure ->
                    if (!gReaderRepository.isAccountSet()) return null
                    // iOS drops the running request when it suspends the app: that is not a sync error.
                    if (liveQueryGate.pauseCount == pausesBefore) {
                        feedStateRepository.emitErrorState(failure.toGReaderSyncError())
                        return null
                    }
                },
            )
        }
    }

    /** From here on every unread article would be deleted right after its download. */
    private fun isPastAutoDelete(outcome: GReaderSyncOutcome): Boolean {
        val threshold = autoDeleteCleaner.thresholdMillis() ?: return false
        val newestUnread = outcome.newestUnreadMillis ?: return false
        return outcome.remainingBookmarked == 0 && newestUnread < threshold
    }
}

internal fun Failure.toGReaderSyncError() = SyncError(
    errorCode = when (this) {
        NetworkFailure.BadToken -> FeedSyncError.GReaderBadToken
        else -> FeedSyncError.SyncFeedsFailed
    },
    // Rejected credentials need the user, not another refresh.
    canRetryRefresh = this != NetworkFailure.BadToken && this != NetworkFailure.Unauthorised,
)

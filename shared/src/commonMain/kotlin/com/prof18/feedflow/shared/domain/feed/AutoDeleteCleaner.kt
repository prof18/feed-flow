package com.prof18.feedflow.shared.domain.feed

import com.prof18.feedflow.core.model.AutoDeletePeriod
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.shared.data.SettingsRepository
import com.prof18.feedflow.shared.domain.feedsync.FeedSyncRepository
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

internal class AutoDeleteCleaner(
    private val databaseHelper: DatabaseHelper,
    private val feedStateRepository: FeedStateRepository,
    private val feedSyncRepository: FeedSyncRepository,
    private val settingsRepository: SettingsRepository,
) {
    /** Articles published before this are deleted. Null when auto-delete is off. */
    fun thresholdMillis(): Long? {
        val period = when (settingsRepository.getAutoDeletePeriod()) {
            AutoDeletePeriod.DISABLED -> return null
            AutoDeletePeriod.ONE_DAY -> 1.days
            AutoDeletePeriod.ONE_WEEK -> 7.days
            AutoDeletePeriod.TWO_WEEKS -> 14.days
            AutoDeletePeriod.ONE_MONTH -> 30.days
        }
        return Clock.System.now().minus(period).toEpochMilliseconds()
    }

    suspend fun cleanOldFeeds(publishToFeedList: Boolean) {
        val threshold = thresholdMillis() ?: return

        val currentFilter = feedStateRepository.currentFeedFilter.value
        val oldFeedIds = databaseHelper.getOldFeedItem(timeThreshold = threshold, feedFilter = currentFilter)
        databaseHelper.deleteOldFeedItems(timeThreshold = threshold, feedFilter = currentFilter)
        feedSyncRepository.deleteFeedItems(oldFeedIds)
        databaseHelper.cleanupOldDeletedItems()
        if (publishToFeedList) {
            feedStateRepository.publishFetchedFeeds()
        }
    }
}

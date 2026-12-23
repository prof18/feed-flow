package com.prof18.feedflow.core.model

sealed interface FeedUpdateStatus {
    val refreshedFeedCount: Int
    val totalFeedCount: Int

    fun isLoading(): Boolean {
        return this is StartedFeedUpdateStatus || this is InProgressFeedUpdateStatus
    }
}

data object NoFeedSourcesStatus : FeedUpdateStatus {
    override val refreshedFeedCount: Int = 0
    override val totalFeedCount: Int = 0
}

data object StartedFeedUpdateStatus : FeedUpdateStatus {
    override val refreshedFeedCount: Int = 0
    override val totalFeedCount: Int = 0
}

data class InProgressFeedUpdateStatus(
    override val refreshedFeedCount: Int,
    override val totalFeedCount: Int,
) : FeedUpdateStatus

/**
 * The newest articles of a FreshRSS, Miniflux or BazQux account are in and older ones keep arriving. It is
 * not a loading status: the list is usable meanwhile, and so are refresh and mark all as read.
 */
data class DownloadingOlderArticlesStatus(
    val downloadedCount: Int,
    val totalCount: Int,
) : FeedUpdateStatus {
    override val refreshedFeedCount: Int = 0
    override val totalFeedCount: Int = 0
}

data object FinishedFeedUpdateStatus : FeedUpdateStatus {
    override val refreshedFeedCount: Int = 0
    override val totalFeedCount: Int = 0
}

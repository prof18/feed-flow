package com.prof18.feedflow.feedsync.greader.domain

/**
 * What one sync did. [remaining] articles are listed by the server but were left for another sync;
 * [remainingBookmarked] of them are bookmarked. [newestUnreadMillis] is the publish date of the newest
 * downloaded article that is not bookmarked.
 */
data class GReaderSyncOutcome(
    val downloaded: Int,
    val remaining: Int,
    val remainingBookmarked: Int,
    val newestUnreadMillis: Long?,
)

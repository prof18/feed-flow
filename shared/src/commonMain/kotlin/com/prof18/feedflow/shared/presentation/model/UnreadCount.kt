package com.prof18.feedflow.shared.presentation.model

/** The unread count of the feed selected at [switchId]. */
data class UnreadCount(
    val switchId: Int,
    val count: Long,
) {
    /** Null while [feedListState] is already on another feed whose count is not loaded yet. */
    fun countFor(feedListState: FeedListState): Long? =
        count.takeIf { switchId == feedListState.switchId }
}

package com.prof18.feedflow.shared.presentation.model

import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedItem
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/** The selected feed with its articles, in one value so a screen never pairs a title with another feed's list. */
data class FeedListState(
    /** Changes each time another feed is selected, and only then. */
    val switchId: Int = 0,
    val feedFilter: FeedFilter = FeedFilter.Timeline,
    val items: ImmutableList<FeedItem> = persistentListOf(),
    /** True from the selection of another feed until its first page is loaded or has failed. */
    val isSwitchingFeed: Boolean = false,
)

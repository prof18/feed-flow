package com.prof18.feedflow.shared.presentation.model

import com.prof18.feedflow.core.model.FeedFilter

sealed class NextFeedPreviewState {
    data class NextFeedPreviewEnabledState(
        /** Null for Uncategorized, whose name is localized in the UI. */
        val title: String?,
        val feedFilter: FeedFilter,
    ) : NextFeedPreviewState()

    data object NextFeedPreviewDisabledState : NextFeedPreviewState()
}

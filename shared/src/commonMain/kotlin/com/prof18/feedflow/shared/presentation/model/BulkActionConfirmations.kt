package com.prof18.feedflow.shared.presentation.model

import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.i18n.FeedFlowStrings

fun FeedFlowStrings.markAllReadConfirmationTitle(feedFilter: FeedFilter): String =
    when (feedFilter) {
        FeedFilter.Timeline, FeedFilter.Read -> markAllReadConfirmationTitleAll
        FeedFilter.Bookmarks -> markAllReadConfirmationTitleBookmarks
        is FeedFilter.Category -> markAllReadConfirmationTitleScoped(feedFilter.feedCategory.title)
        is FeedFilter.Source -> markAllReadConfirmationTitleScoped(feedFilter.feedSource.title)
        FeedFilter.Uncategorized -> markAllReadConfirmationTitleScoped(noCategory)
    }

fun FeedFlowStrings.clearOldArticlesConfirmationTitle(feedFilter: FeedFilter): String =
    when (feedFilter) {
        FeedFilter.Read, FeedFilter.Bookmarks -> clearOldArticlesConfirmationTitleAll
        FeedFilter.Timeline -> clearOldArticlesConfirmationTitleScoped(drawerTitleTimeline)
        is FeedFilter.Category -> clearOldArticlesConfirmationTitleScoped(feedFilter.feedCategory.title)
        is FeedFilter.Source -> clearOldArticlesConfirmationTitleScoped(feedFilter.feedSource.title)
        FeedFilter.Uncategorized -> clearOldArticlesConfirmationTitleScoped(noCategory)
    }

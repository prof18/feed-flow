package com.prof18.feedflow.desktop.ui.components

import androidx.compose.foundation.ContextMenuItem
import com.prof18.feedflow.core.model.ArticleOpenMode
import com.prof18.feedflow.core.model.FeedItem
import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.model.FeedItemUrlInfo
import com.prof18.feedflow.core.model.FeedItemUrlTitle
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.i18n.FeedFlowStrings
import org.jetbrains.jewel.ui.component.ContextMenuDivider

internal fun buildArticleContextMenu(
    feedItem: FeedItem,
    strings: FeedFlowStrings,
    shareMenuLabel: String,
    shareCommentsMenuLabel: String,
    onOpenInBrowser: (FeedItemUrlInfo) -> Unit,
    onBookmarkClick: (FeedItemId, Boolean) -> Unit,
    onReadStatusClick: (FeedItemId, Boolean) -> Unit,
    onCommentClick: (FeedItemUrlInfo) -> Unit,
    onOpenFeedSettings: (FeedSource) -> Unit,
    onOpenFeedWebsite: (String) -> Unit,
    onShareClick: (FeedItemUrlTitle) -> Unit,
    onMarkAllAboveAsRead: (String) -> Unit,
    onMarkAllBelowAsRead: (String) -> Unit,
): List<ContextMenuItem> {
    return buildList {
        add(
            ContextMenuItem(
                if (feedItem.isRead) strings.menuMarkAsUnread else strings.menuMarkAsRead,
            ) { onReadStatusClick(FeedItemId(feedItem.id), !feedItem.isRead) },
        )
        add(
            ContextMenuItem(
                if (feedItem.isBookmarked) strings.menuRemoveFromBookmark else strings.menuAddToBookmark,
            ) { onBookmarkClick(FeedItemId(feedItem.id), !feedItem.isBookmarked) },
        )
        feedItem.url.takeIf(String::isNotBlank)?.let { url ->
            add(ContextMenuItem(shareMenuLabel) { onShareClick(FeedItemUrlTitle(url = url, title = feedItem.title)) })
            add(
                ContextMenuItem(strings.settingsSwipeActionOpenInBrowser) {
                    onOpenInBrowser(
                        feedItem.toArticleUrlInfo().copy(
                            openOnlyOnBrowser = true,
                            articleOpenMode = ArticleOpenMode.PREFERRED_BROWSER,
                        ),
                    )
                    if (!feedItem.isRead) onReadStatusClick(FeedItemId(feedItem.id), true)
                },
            )
        }
        add(ContextMenuDivider)
        feedItem.commentsUrl?.let { commentsUrl ->
            add(
                ContextMenuItem(strings.menuOpenComments) {
                    onCommentClick(
                        FeedItemUrlInfo(
                            id = feedItem.id,
                            url = commentsUrl,
                            title = feedItem.title,
                            openOnlyOnBrowser = true,
                            isBookmarked = feedItem.isBookmarked,
                            articleOpenMode = ArticleOpenMode.PREFERRED_BROWSER,
                            commentsUrl = feedItem.commentsUrl,
                        ),
                    )
                },
            )
            add(
                ContextMenuItem(shareCommentsMenuLabel) {
                    onShareClick(FeedItemUrlTitle(url = commentsUrl, title = feedItem.title))
                },
            )
            add(ContextMenuDivider)
        }
        add(ContextMenuItem(strings.menuMarkAllAboveAsRead) { onMarkAllAboveAsRead(feedItem.id) })
        add(ContextMenuItem(strings.menuMarkAllBelowAsRead) { onMarkAllBelowAsRead(feedItem.id) })
        add(ContextMenuDivider)
        add(ContextMenuItem(strings.openFeedSettings) { onOpenFeedSettings(feedItem.feedSource) })
        feedItem.feedSource.websiteUrlFallback()?.let { websiteUrl ->
            add(ContextMenuItem(strings.openFeedWebsiteButton) { onOpenFeedWebsite(websiteUrl) })
        }
    }
}

internal fun FeedItem.toArticleUrlInfo() =
    FeedItemUrlInfo(
        id = id,
        url = url,
        title = title,
        isBookmarked = isBookmarked,
        articleOpenMode = feedSource.articleOpenMode,
        commentsUrl = commentsUrl,
        imageUrl = imageUrl,
        feedSourceTitle = feedSource.title,
        author = author,
    )

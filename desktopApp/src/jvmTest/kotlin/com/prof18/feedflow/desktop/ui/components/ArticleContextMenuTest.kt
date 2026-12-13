package com.prof18.feedflow.desktop.ui.components

import com.prof18.feedflow.core.model.FeedItem
import com.prof18.feedflow.i18n.EnFeedFlowStrings
import org.jetbrains.jewel.ui.component.ContextMenuDivider
import org.junit.Test
import kotlin.test.assertEquals

class ArticleContextMenuTest {

    @Test
    fun `article actions come first, then comments, mark all and feed actions in separate groups`() {
        val labels = menuLabels(ArticleRowTest.article.copy(commentsUrl = "https://example.com/comments"))

        assertEquals(
            listOf(
                EnFeedFlowStrings.menuMarkAsRead,
                EnFeedFlowStrings.menuAddToBookmark,
                EnFeedFlowStrings.menuCopyLink,
                EnFeedFlowStrings.settingsSwipeActionOpenInBrowser,
                DIVIDER,
                EnFeedFlowStrings.menuOpenComments,
                EnFeedFlowStrings.menuCopyLinkComments,
                DIVIDER,
                EnFeedFlowStrings.menuMarkAllAboveAsRead,
                EnFeedFlowStrings.menuMarkAllBelowAsRead,
                DIVIDER,
                EnFeedFlowStrings.openFeedSettings,
                EnFeedFlowStrings.openFeedWebsiteButton,
            ),
            labels,
        )
    }

    @Test
    fun `article without link or comments skips those items and the comments group`() {
        val labels = menuLabels(ArticleRowTest.article.copy(url = "", isRead = true, isBookmarked = true))

        assertEquals(
            listOf(
                EnFeedFlowStrings.menuMarkAsUnread,
                EnFeedFlowStrings.menuRemoveFromBookmark,
                DIVIDER,
                EnFeedFlowStrings.menuMarkAllAboveAsRead,
                EnFeedFlowStrings.menuMarkAllBelowAsRead,
                DIVIDER,
                EnFeedFlowStrings.openFeedSettings,
                EnFeedFlowStrings.openFeedWebsiteButton,
            ),
            labels,
        )
    }

    private fun menuLabels(feedItem: FeedItem): List<String> =
        buildArticleContextMenu(
            feedItem = feedItem,
            strings = EnFeedFlowStrings,
            shareMenuLabel = EnFeedFlowStrings.menuCopyLink,
            shareCommentsMenuLabel = EnFeedFlowStrings.menuCopyLinkComments,
            onOpenInBrowser = {},
            onBookmarkClick = { _, _ -> },
            onReadStatusClick = { _, _ -> },
            onCommentClick = {},
            onOpenFeedSettings = {},
            onOpenFeedWebsite = {},
            onShareClick = {},
            onMarkAllAboveAsRead = {},
            onMarkAllBelowAsRead = {},
        ).map { item -> if (item === ContextMenuDivider) DIVIDER else item.label }

    private companion object {
        const val DIVIDER = "---"
    }
}

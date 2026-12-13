package com.prof18.feedflow.android.ui.home.components.list

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.prof18.feedflow.android.ui.preview.feedItemsForPreview
import com.prof18.feedflow.android.ui.theme.FeedFlowTheme
import com.prof18.feedflow.android.ui.utils.ProvideFeedFlowStrings
import com.prof18.feedflow.android.ui.utils.rememberFeedFlowStrings
import com.prof18.feedflow.i18n.EnFeedFlowStrings
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FeedItemContextMenuTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `article actions come first and feed actions last`() {
        val feedItem = feedItemsForPreview.first().copy(
            url = "https://example.com/article",
            commentsUrl = "https://example.com/comments",
            isRead = false,
            isBookmarked = false,
        )
        compose.setContent {
            FeedFlowTheme {
                ProvideFeedFlowStrings(rememberFeedFlowStrings()) {
                    FeedItemContextMenu(
                        showMenu = true,
                        feedItem = feedItem,
                        shareMenuLabel = EnFeedFlowStrings.menuShare,
                        shareCommentsMenuLabel = EnFeedFlowStrings.menuShareComments,
                        onBookmarkClick = { _, _ -> },
                        onReadStatusClick = { _, _ -> },
                        onCommentClick = {},
                        closeMenu = {},
                        onShareClick = {},
                        onOpenFeedSettings = {},
                        onOpenFeedWebsite = {},
                        onMarkAllAboveAsRead = {},
                        onMarkAllBelowAsRead = {},
                    )
                }
            }
        }

        val expectedOrder = buildList {
            add(EnFeedFlowStrings.menuMarkAsRead)
            add(EnFeedFlowStrings.menuAddToBookmark)
            add(EnFeedFlowStrings.menuShare)
            add(EnFeedFlowStrings.menuOpenComments)
            add(EnFeedFlowStrings.menuShareComments)
            add(EnFeedFlowStrings.menuMarkAllAboveAsRead)
            add(EnFeedFlowStrings.menuMarkAllBelowAsRead)
            add(EnFeedFlowStrings.openFeedSettings)
            if (feedItem.feedSource.websiteUrlFallback() != null) add(EnFeedFlowStrings.openFeedWebsiteButton)
        }
        val actualOrder = expectedOrder.sortedBy { label ->
            compose.onNodeWithText(label).fetchSemanticsNode().boundsInRoot.top
        }

        assertEquals(expectedOrder, actualOrder)
    }
}

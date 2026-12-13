package com.prof18.feedflow.android.home.drawer

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.prof18.feedflow.android.ui.theme.FeedFlowTheme
import com.prof18.feedflow.android.ui.utils.ProvideFeedFlowStrings
import com.prof18.feedflow.android.ui.utils.rememberFeedFlowStrings
import com.prof18.feedflow.core.model.ArticleOpenMode
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.FeedSourceCategory
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AndroidFeedSourceDrawerItemTest {

    @get:Rule
    val compose = createComposeRule()

    private val feedSource = FeedSource(
        id = "tech-news",
        url = "https://example.com/feed.xml",
        title = "Tech News",
        category = FeedSourceCategory(id = "tech", title = "Tech"),
        lastSyncTimestamp = null,
        logoUrl = null,
        websiteUrl = null,
        fetchFailed = false,
        articleOpenMode = ArticleOpenMode.DEFAULT,
        isHiddenFromTimeline = false,
        isPinned = false,
        isNotificationEnabled = false,
        isHideImagesEnabled = false,
    )

    @Test
    fun `mark all as read asks with the feed name before marking`() {
        val marked = mutableListOf<FeedSource>()
        setItem(onMarkAllReadForFeedSourceClick = { marked += it })

        compose.onNodeWithText("Tech News").performTouchInput { longClick() }
        compose.onNodeWithText("Mark all as read").performClick()

        compose.onNodeWithText("Mark all articles in Tech News as read?").assertExists()
        assertEquals(emptyList<FeedSource>(), marked)

        compose.onNodeWithText("Mark as read").performClick()
        assertEquals(listOf(feedSource), marked)
    }

    private fun setItem(onMarkAllReadForFeedSourceClick: (FeedSource) -> Unit) {
        setContent {
            AndroidFeedSourceDrawerItem(
                feedSource = feedSource,
                label = { Text(feedSource.title) },
                selected = false,
                drawerItemVisualStyle = DefaultDrawerItemVisualStyle,
                onClick = {},
                icon = {},
                onEditFeedClick = {},
                onDeleteFeedSourceClick = {},
                onPinFeedClick = {},
                onChangeFeedCategoryClick = {},
                onOpenWebsite = {},
                onMarkAllReadForFeedSourceClick = onMarkAllReadForFeedSourceClick,
                unreadCount = 3,
            )
        }
    }

    private fun setContent(content: @Composable () -> Unit) {
        compose.setContent {
            FeedFlowTheme {
                ProvideFeedFlowStrings(rememberFeedFlowStrings()) { content() }
            }
        }
    }
}

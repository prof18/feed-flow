package com.prof18.feedflow.android.home.drawer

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
import com.prof18.feedflow.core.model.CategoryNameValidationResult
import com.prof18.feedflow.core.model.DrawerItem
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedSource
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AndroidDrawerFeedSourceByCategoryItemTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `uncategorized asks before marking all as read`() {
        var markedCount = 0
        setUncategorizedItem(unreadCount = 3, onMarkAllRead = { markedCount++ })

        compose.onNodeWithText("Uncategorized").performTouchInput { longClick() }
        compose.onNodeWithText("Mark all as read").performClick()

        compose.onNodeWithText("Mark all articles in Uncategorized as read?").assertExists()
        assertEquals(0, markedCount)

        compose.onNodeWithText("Mark as read").performClick()
        assertEquals(1, markedCount)
    }

    @Test
    fun `uncategorized has no menu when everything is read`() {
        setUncategorizedItem(unreadCount = 0)

        compose.onNodeWithText("Uncategorized").performTouchInput { longClick() }

        compose.onNodeWithText("Mark all as read").assertDoesNotExist()
    }

    private fun setUncategorizedItem(unreadCount: Long, onMarkAllRead: () -> Unit = {}) {
        setContent {
            AndroidDrawerFeedSourceByCategoryItem(
                feedSourceCategoryWrapper = DrawerItem.DrawerFeedSource.FeedSourceCategoryWrapper(
                    feedSourceCategory = null,
                ),
                drawerFeedSources = persistentListOf(DrawerItem.DrawerFeedSource(feedSource, unreadCount)),
                currentFeedFilter = FeedFilter.Timeline,
                drawerItemVisualStyle = DefaultDrawerItemVisualStyle,
                isCategoryExpanded = false,
                onCategoryExpand = {},
                onFeedFilterSelected = {},
                onFeedSourceClick = {},
                onEditFeedClick = {},
                onDeleteFeedSourceClick = {},
                onPinFeedClick = {},
                onChangeFeedCategoryClick = {},
                onOpenWebsite = {},
                onEditCategoryClick = { _, _ -> },
                validateCategoryName = { _, _ -> CategoryNameValidationResult.VALID },
                onDeleteCategoryClick = {},
                onMarkAllReadForFeedSourceClick = {},
                onMarkAllReadForCategoryClick = {},
                onMarkAllReadForUncategorizedClick = onMarkAllRead,
                onDeleteAllFeedsInCategoryByIdClick = {},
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

    private val feedSource = FeedSource(
        id = "loose-feed",
        url = "https://example.com/feed.xml",
        title = "Loose Feed",
        category = null,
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
}

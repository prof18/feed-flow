package com.prof18.feedflow.android.home

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.prof18.feedflow.android.ui.theme.FeedFlowTheme
import com.prof18.feedflow.android.ui.utils.ProvideFeedFlowStrings
import com.prof18.feedflow.android.ui.utils.rememberFeedFlowStrings
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedSourceCategory
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HomeAppBarDropdownMenuTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `refresh item refreshes once and closes the menu`() {
        var refreshCount = 0
        var closeCount = 0
        setMenu(
            feedFilter = FeedFilter.Timeline,
            closeMenu = { closeCount++ },
            onRefreshClick = { refreshCount++ },
        )

        compose.onNodeWithTag(HomeToolbarE2eIds.REFRESH_MENU_ITEM).performClick()

        assertEquals(1, refreshCount)
        assertEquals(1, closeCount)
    }

    @Test
    fun `timeline shows mark all as read`() {
        setMenu(feedFilter = FeedFilter.Timeline)

        compose.onNodeWithTag(HomeToolbarE2eIds.MARK_ALL_READ_MENU_ITEM).assertExists()
    }

    @Test
    fun `bookmarks shows mark all as read`() {
        setMenu(feedFilter = FeedFilter.Bookmarks)

        compose.onNodeWithTag(HomeToolbarE2eIds.MARK_ALL_READ_MENU_ITEM).assertExists()
    }

    @Test
    fun `read hides mark all as read and keeps refresh`() {
        setMenu(feedFilter = FeedFilter.Read)

        compose.onNodeWithTag(HomeToolbarE2eIds.MARK_ALL_READ_MENU_ITEM).assertDoesNotExist()
        compose.onNodeWithTag(HomeToolbarE2eIds.REFRESH_MENU_ITEM).assertExists()
    }

    @Test
    fun `mark all as read in a category asks with the category name and passes that filter`() {
        val tech = FeedFilter.Category(FeedSourceCategory(id = "tech", title = "Tech"))
        val marked = mutableListOf<FeedFilter>()
        setMenu(feedFilter = tech, onMarkAllReadClicked = { marked += it })

        compose.onNodeWithTag(HomeToolbarE2eIds.MARK_ALL_READ_MENU_ITEM).performClick()
        compose.onNodeWithText("Mark all articles in Tech as read?").assertExists()
        assertEquals(emptyList<FeedFilter>(), marked)

        compose.onNodeWithTag(HomeToolbarE2eIds.MARK_ALL_READ_CONFIRM_BUTTON).performClick()
        assertEquals(listOf<FeedFilter>(tech), marked)
    }

    @Test
    fun `delete week-old articles in a category asks with the category name`() {
        val tech = FeedFilter.Category(FeedSourceCategory(id = "tech", title = "Tech"))
        val deleted = mutableListOf<FeedFilter>()
        setMenu(feedFilter = tech, onClearOldArticlesClicked = { deleted += it })

        compose.onNodeWithText("Delete week-old articles").performClick()
        compose.onNodeWithText("Delete week-old articles in Tech?").assertExists()
        compose.onNodeWithText("Delete").performClick()

        assertEquals(listOf<FeedFilter>(tech), deleted)
    }

    @Test
    fun `bookmarks hides delete week-old articles`() {
        setMenu(feedFilter = FeedFilter.Bookmarks)

        compose.onNodeWithText("Delete week-old articles").assertDoesNotExist()
    }

    private fun setMenu(
        feedFilter: FeedFilter,
        closeMenu: () -> Unit = {},
        onRefreshClick: () -> Unit = {},
        onMarkAllReadClicked: (FeedFilter) -> Unit = {},
        onClearOldArticlesClicked: (FeedFilter) -> Unit = {},
    ) {
        setContent {
            HomeAppBarDropdownMenu(
                showMenu = true,
                feedFilter = feedFilter,
                closeMenu = closeMenu,
                onRefreshClick = onRefreshClick,
                onMarkAllReadClicked = onMarkAllReadClicked,
                onClearOldArticlesClicked = onClearOldArticlesClicked,
                onEditFeedClick = {},
                isSyncUploadRequired = false,
                onBackupClick = {},
                onViewOptionsClick = {},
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

package com.prof18.feedflow.android.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.prof18.feedflow.android.home.drawer.DrawerE2eIds
import com.prof18.feedflow.android.ui.theme.FeedFlowTheme
import com.prof18.feedflow.android.ui.utils.ProvideFeedFlowStrings
import com.prof18.feedflow.android.ui.utils.rememberFeedFlowStrings
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedFontSizes
import com.prof18.feedflow.core.model.FeedLayout
import com.prof18.feedflow.core.model.FeedOrder
import com.prof18.feedflow.core.model.FinishedFeedUpdateStatus
import com.prof18.feedflow.core.model.NavDrawerState
import com.prof18.feedflow.core.model.SwipeActionType
import com.prof18.feedflow.core.model.SwipeActions
import com.prof18.feedflow.shared.presentation.model.HomeDisplayState
import com.prof18.feedflow.shared.presentation.model.HomeViewMenuState
import com.prof18.feedflow.shared.presentation.model.NextFeedDisplayState
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HomeFloatingToolbarTest {

    @get:Rule
    val compose = createComposeRule()

    private var isDrawerOpen by mutableStateOf(true)
    private var isDrawerDocked by mutableStateOf(true)
    private var unReadCount by mutableStateOf<Long?>(null)

    @Test
    fun `the sidebar button follows the docked sidebar and opens the modal drawer`() {
        setToolbar()

        assertLabel("Hide sidebar")
        isDrawerOpen = false
        assertLabel("Show sidebar")
        isDrawerDocked = false
        assertLabel("Open navigation menu")
    }

    @Test
    fun `the unread count stays out of the title until it has loaded`() {
        setToolbar()

        compose.onNodeWithText("0").assertDoesNotExist()
        unReadCount = 0
        compose.onNodeWithText("0").assertIsDisplayed()
    }

    private fun setToolbar() {
        compose.setContent {
            FeedFlowTheme {
                ProvideFeedFlowStrings(rememberFeedFlowStrings()) {
                    HomeFloatingToolbar(
                        displayState = displayState.copy(unReadCount = unReadCount),
                        showDrawerMenu = true,
                        isDrawerOpen = isDrawerOpen,
                        isDrawerDocked = isDrawerDocked,
                        onDrawerMenuClick = {},
                        onMarkAllReadClicked = {},
                        onClearOldArticlesClicked = {},
                        onRefreshClick = {},
                        onSearchClick = {},
                        onEditFeedClick = {},
                        onBackupClick = {},
                        viewMenuState = HomeViewMenuState(FeedOrder.NEWEST_FIRST, showReadArticlesTimeline = false),
                        onFeedOrderChange = {},
                        onShowReadArticlesTimelineChange = {},
                    )
                }
            }
        }
    }

    private fun assertLabel(label: String) {
        compose.onNodeWithTag(DrawerE2eIds.MENU_BUTTON).assertContentDescriptionEquals(label)
    }

    private val displayState = HomeDisplayState(
        feedItems = persistentListOf(),
        navDrawerState = NavDrawerState(),
        unReadCount = 0,
        isUnreadCountHidden = false,
        feedUpdateStatus = FinishedFeedUpdateStatus,
        feedFontSizes = FeedFontSizes(),
        currentFeedFilter = FeedFilter.Timeline,
        nextFeedDisplayState = NextFeedDisplayState.NextFeedDisplayDisabledState,
        swipeActions = SwipeActions(SwipeActionType.NONE, SwipeActionType.NONE),
        feedLayout = FeedLayout.LIST,
        isGridLayoutEnabled = false,
    )
}

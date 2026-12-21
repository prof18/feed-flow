package com.prof18.feedflow.android.home

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.prof18.feedflow.android.ui.home.FeedListActions
import com.prof18.feedflow.android.ui.home.FeedManagementActions
import com.prof18.feedflow.android.ui.home.ShareBehavior
import com.prof18.feedflow.android.ui.theme.FeedFlowTheme
import com.prof18.feedflow.android.ui.utils.ProvideFeedFlowStrings
import com.prof18.feedflow.android.ui.utils.rememberFeedFlowStrings
import com.prof18.feedflow.core.model.ArticleOpenMode
import com.prof18.feedflow.core.model.CategoryNameValidationResult
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedFontSizes
import com.prof18.feedflow.core.model.FeedItem
import com.prof18.feedflow.core.model.FeedLayout
import com.prof18.feedflow.core.model.FeedOrder
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.FinishedFeedUpdateStatus
import com.prof18.feedflow.core.model.NavDrawerState
import com.prof18.feedflow.core.model.SwipeActionType
import com.prof18.feedflow.core.model.SwipeActions
import com.prof18.feedflow.i18n.EnFeedFlowStrings
import com.prof18.feedflow.shared.presentation.model.HomeDisplayState
import com.prof18.feedflow.shared.presentation.model.HomeViewMenuState
import com.prof18.feedflow.shared.presentation.model.NextFeedDisplayState
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AndroidFeedSwitchTest {

    @get:Rule
    val compose = createComposeRule()

    private var displayState by mutableStateOf(displayState(switchId = 0, articlesOf = "First"))
    private var isHomeVisible by mutableStateOf(true)
    private val listState = LazyListState()

    @Test
    fun `a selected feed shows neither the empty message nor an early spinner while it loads`() {
        compose.mainClock.autoAdvance = false
        setContent()

        displayState = displayState(switchId = 1, isSwitchingFeed = true)
        compose.mainClock.advanceTimeBy(200)
        emptyMessage().assertDoesNotExist()
        spinner().assertDoesNotExist()

        compose.mainClock.advanceTimeBy(200)
        emptyMessage().assertDoesNotExist()
        spinner().assertIsDisplayed()

        displayState = displayState(switchId = 1)
        compose.mainClock.advanceTimeBy(1_000)
        emptyMessage().assertIsDisplayed()
        spinner().assertDoesNotExist()
    }

    @Test
    fun `a feed loaded within one frame opens at its first article`() {
        setContent()
        compose.runOnIdle { runBlocking { listState.scrollToItem(20) } }
        compose.waitForIdle()

        displayState = displayState(switchId = 1, articlesOf = "Second")
        compose.waitForIdle()

        assertEquals(0, listState.firstVisibleItemIndex)
        compose.onNodeWithText("Second 0").assertIsDisplayed()
    }

    @Test
    fun `coming back to home keeps the position unless another feed was opened meanwhile`() {
        setContent()
        compose.runOnIdle { runBlocking { listState.scrollToItem(20) } }

        isHomeVisible = false
        compose.waitForIdle()
        isHomeVisible = true
        compose.waitForIdle()
        assertEquals(20, listState.firstVisibleItemIndex)

        isHomeVisible = false
        compose.waitForIdle()
        displayState = displayState(switchId = 1, articlesOf = "Second")
        isHomeVisible = true
        compose.waitForIdle()
        assertEquals(0, listState.firstVisibleItemIndex)
    }

    private fun emptyMessage() = compose.onNodeWithText(EnFeedFlowStrings.emptyFeedMessage)

    private fun spinner() = compose.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate))

    private fun setContent() {
        compose.setContent {
            FeedFlowTheme {
                ProvideFeedFlowStrings(rememberFeedFlowStrings()) {
                    val savedState = rememberSaveableStateHolder()
                    if (isHomeVisible) {
                        savedState.SaveableStateProvider("home") {
                            AndroidHomeScreenContent(
                                displayState = displayState,
                                feedListActions = feedListActions,
                                feedManagementActions = feedManagementActions,
                                shareBehavior = ShareBehavior({}, "", ""),
                                listState = listState,
                                snackbarHostState = SnackbarHostState(),
                                onSearchClick = {},
                                viewMenuState = HomeViewMenuState(
                                    feedOrder = FeedOrder.NEWEST_FIRST,
                                    showReadArticlesTimeline = false,
                                ),
                                onFeedOrderChange = {},
                                onShowReadArticlesTimelineChange = {},
                            )
                        }
                    }
                }
            }
        }
    }

    private fun displayState(
        switchId: Int,
        articlesOf: String? = null,
        isSwitchingFeed: Boolean = false,
    ) = HomeDisplayState(
        feedItems = articlesOf?.let(::articles) ?: persistentListOf(),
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
        isSwitchingFeed = isSwitchingFeed,
        switchId = switchId,
    )

    private fun articles(prefix: String) = List(size = 40) { index ->
        FeedItem(
            id = "$prefix-$index",
            url = "https://example.com/$index",
            title = "$prefix $index",
            subtitle = null,
            content = null,
            imageUrl = null,
            feedSource = feedSource,
            pubDateMillis = 0,
            isRead = false,
            dateString = null,
            commentsUrl = null,
            isBookmarked = false,
        )
    }.toImmutableList()

    private val feedSource
        get() = FeedSource(
            id = "source",
            url = "https://example.com",
            title = "Source",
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

    private val feedListActions = FeedListActions(
        onClearOldArticlesClicked = {},
        onDeleteDatabaseClick = {},
        refreshData = {},
        requestNewData = {},
        markAllRead = {},
        onBackToTimelineClick = {},
        onVisibleFeedItemsChanged = {},
        markAsRead = {},
        openUrl = {},
        openInBrowser = {},
        updateBookmarkStatus = { _, _ -> },
        updateReadStatus = { _, _ -> },
        markAllAboveAsRead = {},
        markAllBelowAsRead = {},
    )

    private val feedManagementActions = FeedManagementActions(
        onAddFeedClick = {},
        onFeedFilterSelected = {},
        onEditFeedClick = {},
        onDeleteFeedSourceClick = {},
        onPinFeedClick = {},
        onEditCategoryClick = { _, _ -> },
        validateCategoryName = { _, _ -> CategoryNameValidationResult.VALID },
        onDeleteCategoryClick = {},
        onChangeFeedCategoryClick = {},
        onOpenWebsite = {},
    )
}

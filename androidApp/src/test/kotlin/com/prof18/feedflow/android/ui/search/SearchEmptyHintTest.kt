package com.prof18.feedflow.android.ui.search

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.prof18.feedflow.android.ui.theme.FeedFlowTheme
import com.prof18.feedflow.android.ui.utils.ProvideFeedFlowStrings
import com.prof18.feedflow.android.ui.utils.rememberFeedFlowStrings
import com.prof18.feedflow.core.model.FeedFontSizes
import com.prof18.feedflow.core.model.SearchFilter
import com.prof18.feedflow.core.model.SearchState
import com.prof18.feedflow.core.model.SwipeActionType
import com.prof18.feedflow.core.model.SwipeActions
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SearchEmptyHintTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `the hint shows while the query is blank`() {
        setSearch(query = "")

        compose.onNodeWithText(HINT_TITLE).assertIsDisplayed()
    }

    @Test
    fun `the hint hides while a typed query is still searching`() {
        setSearch(query = "Pixel")

        compose.onNodeWithText(HINT_TITLE).assertDoesNotExist()
    }

    private fun setSearch(query: String) {
        compose.setContent {
            FeedFlowTheme {
                ProvideFeedFlowStrings(rememberFeedFlowStrings()) {
                    SearchScreenContent(
                        searchState = SearchState.EmptyState,
                        searchQuery = query,
                        searchFilter = SearchFilter.All,
                        currentFeedFilter = null,
                        feedFontSizes = FeedFontSizes(),
                        shareMenuLabel = "Share",
                        shareCommentsMenuLabel = "Share with comments",
                        updateSearchQuery = {},
                        onSearchFilterSelected = {},
                        navigateBack = {},
                        onFeedItemClick = {},
                        onBookmarkClick = { _, _ -> },
                        onReadStatusClick = { _, _ -> },
                        onMarkAllAboveAsRead = {},
                        onMarkAllBelowAsRead = {},
                        onCommentClick = {},
                        onShareClick = {},
                        onOpenFeedSettings = {},
                        onOpenFeedWebsite = {},
                        swipeActions = SwipeActions(
                            leftSwipeAction = SwipeActionType.NONE,
                            rightSwipeAction = SwipeActionType.NONE,
                        ),
                        onOpenInBrowser = {},
                    )
                }
            }
        }
    }

    private companion object {
        const val HINT_TITLE = "Search titles and descriptions"
    }
}

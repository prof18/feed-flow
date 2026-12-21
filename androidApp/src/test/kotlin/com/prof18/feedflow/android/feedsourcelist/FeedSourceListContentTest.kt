package com.prof18.feedflow.android.feedsourcelist

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.prof18.feedflow.android.ui.theme.FeedFlowTheme
import com.prof18.feedflow.android.ui.utils.ProvideFeedFlowStrings
import com.prof18.feedflow.android.ui.utils.rememberFeedFlowStrings
import com.prof18.feedflow.core.model.FeedSourceListState
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FeedSourceListContentTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `empty feeds screen offers to add a feed`() {
        var addFeedOpened = false
        compose.setContent {
            FeedFlowTheme {
                ProvideFeedFlowStrings(rememberFeedFlowStrings()) {
                    FeedSourceListContent(
                        feedSourceListState = FeedSourceListState(
                            feedSourcesWithoutCategory = persistentListOf(),
                            feedSourcesWithCategory = persistentListOf(),
                        ),
                        onAddFeedClick = { addFeedOpened = true },
                        onDeleteFeedClick = {},
                        onExpandClicked = {},
                        navigateBack = {},
                        onRenameFeedSourceClick = { _, _ -> },
                        onEditFeedSourceClick = {},
                        onPinFeedClick = {},
                        onChangeFeedCategoryClick = {},
                        onOpenWebsite = {},
                    )
                }
            }
        }

        compose.onNodeWithText("Add feed").performClick()

        assertTrue(addFeedOpened)
    }
}

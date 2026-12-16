package com.prof18.feedflow.android.ui.feed

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import com.prof18.feedflow.android.ui.feed.addfeed.AddFeedContent
import com.prof18.feedflow.android.ui.theme.FeedFlowTheme
import com.prof18.feedflow.android.ui.utils.ProvideFeedFlowStrings
import com.prof18.feedflow.android.ui.utils.rememberFeedFlowStrings
import com.prof18.feedflow.core.model.CategoriesState
import com.prof18.feedflow.i18n.EnFeedFlowStrings
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h2000dp")
class AddFeedFormTest {
    @get:Rule
    val compose = createComposeRule()

    private var submissions = 0

    @Test
    fun keyboardDoneAddsTheFeed() {
        setContent()

        pressDone()

        assertEquals(1, submissions)
    }

    @Test
    fun keyboardDoneDoesNothingWithoutALink() {
        setContent(feedUrl = " ")

        pressDone()

        assertEquals(0, submissions)
    }

    @Test
    fun keyboardDoneDoesNotSkipTheAddAnywayConfirmation() {
        setContent(canForceAdd = true)

        pressDone()

        assertEquals(0, submissions)
    }

    @Test
    fun tappingTheAcknowledgementTextEnablesAddAnyway() {
        setContent(canForceAdd = true)
        compose.onNodeWithText(EnFeedFlowStrings.addFeedAnywayButton).assertIsNotEnabled()

        compose.onNodeWithText(EnFeedFlowStrings.addFeedAnywayAcknowledgement).performClick()

        compose.onNodeWithText(EnFeedFlowStrings.addFeedAnywayButton).assertIsEnabled()
    }

    private fun pressDone() {
        compose.onNodeWithTag(FeedFormE2eIds.ADD_FEED_URL_INPUT).performImeAction()
        compose.waitForIdle()
    }

    private fun setContent(
        feedUrl: String = "https://www.ablog.com/feed",
        canForceAdd: Boolean = false,
    ) {
        compose.setContent {
            FeedFlowTheme {
                ProvideFeedFlowStrings(rememberFeedFlowStrings()) {
                    AddFeedContent(
                        feedUrl = feedUrl,
                        showError = canForceAdd,
                        showLoading = false,
                        errorMessage = "",
                        categoriesState = CategoriesState(),
                        onFeedUrlUpdated = {},
                        addFeed = { submissions++ },
                        onCategorySelectorClick = {},
                        isNotificationEnabled = false,
                        canForceAdd = canForceAdd,
                        onForceAddFeed = {},
                    )
                }
            }
        }
    }
}

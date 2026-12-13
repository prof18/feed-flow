package com.prof18.feedflow.android.home

import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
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
class MarkAllReadWithConfirmationTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `the request still opens the dialog after the filter changes`() {
        val category = FeedFilter.Category(FeedSourceCategory(id = "tech", title = "Tech"))
        var feedFilter: FeedFilter by mutableStateOf(FeedFilter.Timeline)
        val marked = mutableListOf<FeedFilter>()
        compose.setContent {
            FeedFlowTheme {
                ProvideFeedFlowStrings(rememberFeedFlowStrings()) {
                    val request = rememberMarkAllReadWithConfirmation(feedFilter) { marked += it }
                    Button(onClick = request) { Text("Footer") }
                }
            }
        }

        feedFilter = category
        compose.onNodeWithText("Footer").performClick()
        compose.onNodeWithText("Mark all articles in Tech as read?").assertExists()

        compose.onNodeWithText("Mark as read").performClick()
        assertEquals(listOf<FeedFilter>(category), marked)
    }
}

package com.prof18.feedflow.android.readermode

import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.requestFocus
import androidx.test.platform.app.InstrumentationRegistry
import com.prof18.feedflow.android.ui.theme.FeedFlowTheme
import com.prof18.feedflow.android.ui.utils.ProvideFeedFlowStrings
import com.prof18.feedflow.android.ui.utils.rememberFeedFlowStrings
import com.prof18.feedflow.core.model.ArticleReportUiState
import com.prof18.feedflow.core.model.ReaderFontFamily
import com.prof18.feedflow.core.model.ReaderModeState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReaderModeFloatingToolbarTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `previous and next take keyboard focus while the toolbar is collapsed`() {
        // Buttons only take focus outside touch mode, as after a key press.
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        compose.setContent {
            FeedFlowTheme {
                ProvideFeedFlowStrings(rememberFeedFlowStrings()) {
                    ReaderModeFloatingToolbar(
                        readerModeState = ReaderModeState.ContentNotAvailable(
                            url = "https://example.com/article",
                            id = "article",
                            isBookmarked = false,
                        ),
                        fontSize = 16,
                        expanded = false,
                        canNavigatePrevious = true,
                        canNavigateNext = true,
                        onNavigateToPrevious = {},
                        onNavigateToNext = {},
                        onBookmarkClick = { _, _ -> },
                        openInBrowser = {},
                        onShareClick = { _, _ -> },
                        onArchiveClick = {},
                        onCommentsClick = {},
                        onToggleContentSource = {},
                        onListenClick = {},
                        isPreparingSpeech = false,
                        isSpeechPlaying = false,
                        onFontSizeChange = {},
                        lineHeight = 24,
                        onLineHeightChange = {},
                        titleFontSize = 24,
                        onTitleFontSizeChange = {},
                        headlineFont = ReaderFontFamily.SYSTEM,
                        bodyFont = ReaderFontFamily.SYSTEM,
                        onFontFamiliesChange = { _, _ -> },
                        articleReportState = ArticleReportUiState(),
                        onReportArticle = {},
                    )
                }
            }
        }

        listOf(ReaderModeE2eIds.PREVIOUS_BUTTON, ReaderModeE2eIds.NEXT_BUTTON).forEach { tag ->
            compose.onNodeWithTag(tag).requestFocus().assertIsFocused()
        }
    }
}

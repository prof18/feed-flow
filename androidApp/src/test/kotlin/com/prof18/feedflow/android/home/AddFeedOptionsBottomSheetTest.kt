package com.prof18.feedflow.android.home

import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import com.prof18.feedflow.android.ui.theme.FeedFlowTheme
import com.prof18.feedflow.android.ui.utils.ProvideFeedFlowStrings
import com.prof18.feedflow.android.ui.utils.rememberFeedFlowStrings
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "notnight")
class AddFeedOptionsBottomSheetTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `sheet is dark when the app theme is dark and the system is light`() {
        compose.setContent {
            FeedFlowTheme(darkTheme = true) {
                ProvideFeedFlowStrings(rememberFeedFlowStrings()) {
                    AddFeedOptionsBottomSheet(
                        onAddFeedClick = {},
                        onFeedSuggestionsClick = {},
                        onImportExportClick = {},
                        onDismiss = {},
                    )
                }
            }
        }

        val row = compose.onNode(hasText("Add feed") and hasClickAction()).captureToImage().toPixelMap()
        val background = row[row.width - 2, row.height / 2]

        assertTrue("Row background $background is light", background.luminance() < 0.2f)
    }
}

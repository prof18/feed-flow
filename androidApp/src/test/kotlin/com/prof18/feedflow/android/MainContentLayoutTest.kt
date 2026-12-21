package com.prof18.feedflow.android

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.WindowInsets
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import com.prof18.feedflow.android.ui.theme.FeedFlowTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MainContentLayoutTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `a message sits right above the navigation bar`() {
        setLayout(nowPlaying = null)

        assertDpEquals(screenBottom() - 48.dp, messageBottom())
    }

    @Test
    fun `a message sits right above the Now playing bar`() {
        setLayout {
            Box(Modifier.testTag("now_playing").fillMaxWidth().navigationBarsPadding().height(60.dp))
        }

        // The bar already covers the navigation bar, so no second 48dp is added.
        assertDpEquals(screenBottom() - 48.dp - 60.dp, messageBottom())
    }

    private fun setLayout(nowPlaying: (@Composable () -> Unit)?) {
        val snackbarHostState = SnackbarHostState()
        compose.setContent {
            // Robolectric's default screen is mdpi, so 48px is 48dp.
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 48))
                .build()
            DeviceConfigurationOverride(DeviceConfigurationOverride.WindowInsets(insets)) {
                FeedFlowTheme {
                    LaunchedEffect(Unit) {
                        snackbarHostState.showSnackbar("Sync failed", duration = SnackbarDuration.Indefinite)
                    }
                    MainContentLayout(
                        snackbarHostState = snackbarHostState,
                        nowPlaying = nowPlaying,
                        modifier = Modifier.testTag("screen"),
                    ) {
                        Box(Modifier.fillMaxSize())
                    }
                }
            }
        }
    }

    private fun screenBottom(): Dp = compose.onNodeWithTag("screen").getUnclippedBoundsInRoot().bottom

    private fun messageBottom(): Dp =
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)).getUnclippedBoundsInRoot().bottom

    private fun assertDpEquals(expected: Dp, actual: Dp) = assertEquals(expected.value, actual.value, 1f)
}

package com.prof18.feedflow.desktop.reaadermode

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import com.prof18.feedflow.desktop.ui.LocalFeedFlowStrings
import com.prof18.feedflow.desktop.ui.components.FeedFlowTheme
import com.prof18.feedflow.i18n.EnFeedFlowStrings
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals

class ReaderArticleNavigationTest {

    // The Compose test rule sends pointer input to the node under test, past any popup above it. A scene routes
    // it like the app window does.
    @Test
    fun `previous and next take clicks while their tooltip shows`() = runTest {
        val clicks = mutableListOf<String>()
        var pillEnd = Offset.Zero
        val scene = ImageComposeScene(
            width = WINDOW_WIDTH,
            height = WINDOW_HEIGHT,
            coroutineContext = StandardTestDispatcher(testScheduler),
        ) {
            CompositionLocalProvider(LocalFeedFlowStrings provides EnFeedFlowStrings) {
                FeedFlowTheme(darkTheme = false, useOledTheme = false) {
                    Box(Modifier.fillMaxSize()) {
                        ReaderArticleNavigation(
                            canNavigatePrevious = true,
                            canNavigateNext = true,
                            onPrevious = { clicks += "previous" },
                            onNext = { clicks += "next" },
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(16.dp)
                                .onGloballyPositioned { pillEnd = it.boundsInWindow().bottomRight },
                        )
                    }
                }
            }
        }
        try {
            settle(scene)
            val next = pillEnd - Offset(x = 20f, y = 20f)
            val previous = pillEnd - Offset(x = 60f, y = 20f)

            hoverUntilTooltipShows(scene, next)
            click(scene, next)
            assertEquals(listOf("next"), clicks, "Next must take the click under its tooltip")

            hoverUntilTooltipShows(scene, previous)
            click(scene, previous)
            assertEquals(listOf("next", "previous"), clicks, "Previous must take the click under its tooltip")
        } finally {
            scene.close()
        }
    }

    private fun TestScope.hoverUntilTooltipShows(scene: ImageComposeScene, position: Offset) {
        scene.sendPointerEvent(PointerEventType.Move, position, timeMillis = currentTime)
        settle(scene)
    }

    private fun TestScope.click(scene: ImageComposeScene, position: Offset) {
        scene.sendPointerEvent(
            PointerEventType.Press,
            position,
            timeMillis = currentTime,
            button = PointerButton.Primary,
        )
        scene.sendPointerEvent(
            PointerEventType.Release,
            position,
            timeMillis = currentTime,
            button = PointerButton.Primary,
        )
        settle(scene)
    }

    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(FRAMES) {
            advanceTimeBy(FRAME_MILLIS)
            runCurrent()
            scene.render(currentTime * NANOS_PER_MILLI)
        }
    }

    private companion object {
        const val WINDOW_WIDTH = 800
        const val WINDOW_HEIGHT = 600
        const val FRAME_MILLIS = 50L
        const val FRAMES = 20
        const val NANOS_PER_MILLI = 1_000_000L
    }
}

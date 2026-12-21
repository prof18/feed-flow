package com.prof18.feedflow.android.audio

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertRangeInfoEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.prof18.feedflow.android.ui.theme.FeedFlowTheme
import com.prof18.feedflow.android.ui.utils.ProvideFeedFlowStrings
import com.prof18.feedflow.android.ui.utils.rememberFeedFlowStrings
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AudioPlayerDockTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `preparing speech offers cancel and no playback controls`() {
        var closed = 0
        setContent { Dock(preparing, onClose = { closed++ }) }

        listOf("audio_pause", "audio_play", "audio_seek").forEach { tag ->
            compose.onNodeWithTag(tag).assertDoesNotExist()
        }
        compose.onNodeWithContentDescription("Cancel").performClick()
        assertEquals(1, closed)
    }

    @Test
    fun `playing speech shows how much is prepared instead of a seek bar until the article is generated`() {
        setContent { Dock(generating) }

        compose.onNodeWithTag("audio_pause").assertIsDisplayed()
        compose.onNodeWithTag("audio_position").assertIsDisplayed()
        compose.onNodeWithTag("audio_prepared")
            .assertRangeInfoEquals(ProgressBarRangeInfo(current = 0.4f, range = 0f..1f))
        compose.onNodeWithText("Preparing…").assertIsDisplayed()
        compose.onNodeWithTag("audio_seek").assertDoesNotExist()
        compose.onNodeWithTag("audio_duration").assertDoesNotExist()
    }

    @Test
    fun `dock keeps its size from the first tap until the article can be seeked`() {
        var state by mutableStateOf(preparing)
        setContent { Dock(state) }
        val height = dockHeight()

        state = generating
        assertEquals(height, dockHeight())

        state = generating.copy(isLoading = true)
        assertEquals(height, dockHeight())

        state = generating.copy(isGeneratingSpeech = false, durationMs = 60_000, canSeek = true)
        compose.onNodeWithTag("audio_seek").assertIsDisplayed()
        compose.onNodeWithTag("audio_prepared").assertDoesNotExist()
        assertEquals(height, dockHeight())
    }

    @Test
    fun `now playing bar says the article is being prepared and offers only cancel`() {
        var closed = 0
        setContent { NowPlayingIndicator(preparing, onOpenEpisode = {}, onToggle = {}, onClose = { closed++ }) }

        compose.onNodeWithText("Preparing article audio…").assertIsDisplayed()
        compose.onNodeWithTag("audio_mini_pause").assertDoesNotExist()
        compose.onNodeWithTag("audio_mini_play").assertDoesNotExist()
        compose.onNodeWithContentDescription("Cancel").performClick()
        assertEquals(1, closed)
    }

    @Test
    fun `paused now playing bar can be closed without opening the episode`() {
        var closed = 0
        var opened = 0
        setContent {
            NowPlayingIndicator(paused, onOpenEpisode = { opened++ }, onToggle = {}, onClose = { closed++ })
        }

        compose.onNodeWithTag("audio_mini_play").assertIsDisplayed()
        compose.onNodeWithContentDescription("Close player").performClick()
        assertEquals(1, closed)
        assertEquals(0, opened)
    }

    @Test
    fun `times over an hour show hours`() {
        setContent { Dock(paused.copy(positionMs = 3_605_000, durationMs = 4_500_000)) }

        compose.onNodeWithTag("audio_position").assertTextEquals("1:00:05")
        compose.onNodeWithTag("audio_duration").assertTextEquals("1:15:00")
    }

    @Test
    fun `seek bar speaks the position as a time`() {
        setContent { Dock(paused.copy(positionMs = 3_725_000, durationMs = 4_500_000)) }

        compose.onNodeWithTag("audio_seek").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "1 hour, 2 minutes, 5 seconds"),
        )
    }

    @Test
    fun `speed menu marks the current speed`() {
        setContent { Dock(paused.copy(playbackSpeed = AudioPlaybackSpeed.ONE_AND_HALF)) }

        compose.onNodeWithTag("audio_speed").performClick()

        compose.onNodeWithTag("audio_speed_1.5").assertIsSelected()
        compose.onNodeWithTag("audio_speed_1").assertIsNotSelected()
    }

    @Composable
    private fun Dock(state: AudioPlaybackState, onClose: () -> Unit = {}) {
        AudioPlayerDock(
            state = state,
            onToggle = {},
            onClose = onClose,
            onSeek = {},
            onPlaybackSpeedChange = {},
            onOpenEpisode = null,
            onOpenExternal = {},
        )
    }

    private fun dockHeight(): Int {
        compose.waitForIdle()
        return compose.onNodeWithTag("audio_player").fetchSemanticsNode().size.height
    }

    private fun setContent(content: @Composable () -> Unit) {
        compose.setContent {
            FeedFlowTheme {
                ProvideFeedFlowStrings(rememberFeedFlowStrings()) { content() }
            }
        }
    }

    private val speech = AudioEpisode(
        itemId = "article",
        url = "",
        title = "Article",
        feedName = "Feed",
        artworkUrl = null,
        kind = AudioSourceKind.SPEECH,
        contentKey = "key",
    )

    private val preparing = AudioPlaybackState(
        episode = speech,
        isPlaying = true,
        isLoading = true,
        isPreparingSpeech = true,
        isGeneratingSpeech = true,
    )

    private val generating = preparing.copy(
        isLoading = false,
        isPreparingSpeech = false,
        positionMs = 5_000,
        preparedFraction = 0.4f,
    )

    private val paused = AudioPlaybackState(
        episode = speech.copy(kind = AudioSourceKind.PODCAST),
        durationMs = 60_000,
        canSeek = true,
    )
}

package com.prof18.feedflow.android.audio

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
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
    fun `playing speech hides the seek bar and total until the article is generated`() {
        setContent {
            Dock(
                AudioPlaybackState(
                    episode = speech,
                    isPlaying = true,
                    isGeneratingSpeech = true,
                    positionMs = 5_000,
                ),
            )
        }

        compose.onNodeWithTag("audio_pause").assertIsDisplayed()
        compose.onNodeWithTag("audio_position").assertIsDisplayed()
        compose.onNodeWithTag("audio_seek").assertDoesNotExist()
        compose.onNodeWithTag("audio_duration").assertDoesNotExist()
    }

    @Test
    fun `now playing bar says the article is being prepared and offers no playback control`() {
        setContent { NowPlayingIndicator(preparing, onOpenEpisode = {}, onToggle = {}) }

        compose.onNodeWithText("Preparing article audio…").assertIsDisplayed()
        compose.onNodeWithTag("audio_mini_pause").assertDoesNotExist()
        compose.onNodeWithTag("audio_mini_play").assertDoesNotExist()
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
}

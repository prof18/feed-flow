package com.prof18.feedflow.android.audio

import android.app.Application
import android.os.Build
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.model.ReaderModeData
import com.prof18.feedflow.shared.domain.audio.AudioPlaybackPositionRepository
import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [Build.VERSION_CODES.O])
class SpeechSessionPlayerTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val generator = TestSpeechGenerator(writeAudio = ::writeSilence)
    private lateinit var exoPlayer: ExoPlayer
    private lateinit var audio: AndroidAudioPlayer
    private lateinit var session: SpeechSessionPlayer

    @Before
    fun setUp() {
        exoPlayer = ExoPlayer.Builder(context).build()
        audio = AndroidAudioPlayer(
            context = context,
            positions = AudioPlaybackPositionRepository(MapSettings()),
            speechGenerator = generator,
            speechText = { _, _ -> listOf("First", "Second") },
        )
        session = SpeechSessionPlayer(exoPlayer, audio, scope)
        audio.attach(exoPlayer)
        audio.playReaderSpeech(article, "Untitled")
        waitUntil("generation requested") { generator.generations.isNotEmpty() }
    }

    @After
    fun tearDown() {
        audio.close()
        scope.cancel()
        session.release()
    }

    @Test
    fun `segments appear as one article without track navigation while they are generated`() {
        generator.generations.single().emit(durationMs = 5_000)
        generator.generations.single().emit(durationMs = 5_000)
        waitUntil("playing") { session.isPlaying && exoPlayer.mediaItemCount == 2 }

        assertEquals(1, session.mediaItemCount)
        assertEquals("Article title", session.mediaMetadata.title)
        assertEquals(C.TIME_UNSET, session.duration)
        assertFalse(session.isCurrentMediaItemSeekable)
        listOf(
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SET_REPEAT_MODE,
            Player.COMMAND_SET_SHUFFLE_MODE,
            Player.COMMAND_CHANGE_MEDIA_ITEMS,
            Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
            Player.COMMAND_SEEK_FORWARD,
        ).forEach { command ->
            assertFalse("Command $command must not reach single segments", session.isCommandAvailable(command))
        }
        assertTrue(session.isCommandAvailable(Player.COMMAND_PLAY_PAUSE))
    }

    @Test
    fun `finished article has its total duration and seeks to an article position`() {
        generator.generations.single().emit(durationMs = 5_000)
        generator.generations.single().emit(durationMs = 5_000)
        generator.generations.single().complete()
        waitUntil("total duration") { session.duration == 10_000L }
        session.pause()

        session.seekTo(7_000)
        waitUntil("seek finished") { session.playbackState == Player.STATE_READY }

        assertEquals(1, exoPlayer.currentMediaItemIndex)
        assertEquals(7_000, session.currentPosition)
        assertEquals(7_000, audio.state.value.positionMs)
    }

    @Test
    fun `session keeps buffering when playback catches up with generation`() {
        generator.generations.single().emit(durationMs = 500)

        waitUntil("first segment ended") { exoPlayer.playbackState == Player.STATE_ENDED }

        assertEquals(Player.STATE_BUFFERING, session.playbackState)
        assertTrue(session.playWhenReady)
    }

    @Test
    fun `repeat and shuffle chosen for a podcast do not stop an article at its first segment`() {
        exoPlayer.repeatMode = Player.REPEAT_MODE_ONE
        exoPlayer.shuffleModeEnabled = true
        generator.generations.single().emit(durationMs = 500)
        generator.generations.single().emit(durationMs = 5_000)

        waitUntil("second segment plays") { exoPlayer.currentMediaItemIndex == 1 }

        assertFalse(exoPlayer.shuffleModeEnabled)
    }

    @Test
    fun `failed article offers no seeking`() {
        generator.generations.single().emit(durationMs = 500)
        waitUntil("playing") { session.isPlaying }
        generator.directories.single().deleteRecursively()
        generator.generations.single().emit(durationMs = 5_000)
        generator.generations.single().complete()
        waitUntil("playback failed") { audio.state.value.failed }

        assertEquals(5_500, session.duration)
        assertFalse(session.isCurrentMediaItemSeekable)
        assertFalse(session.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM))
    }

    /** Playback runs on ExoPlayer's own thread and on Robolectric's clock, so both need time to move on. */
    private fun waitUntil(description: String, condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (!condition()) {
            check(System.nanoTime() < deadline) { "Timed out waiting for: $description" }
            shadowOf(Looper.getMainLooper()).idleFor(20, TimeUnit.MILLISECONDS)
            Thread.sleep(5)
        }
    }

    private val article = ReaderModeData(
        id = FeedItemId("article"),
        title = "Article title",
        content = "Article body.",
        url = "https://example.com/article",
        baseUrl = "https://example.com/",
        fontSize = 16,
        lineHeight = 0,
        isBookmarked = false,
        siteName = "Example Feed",
    )
}

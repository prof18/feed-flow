package com.prof18.feedflow.android.audio

import android.app.Application
import android.os.Build
import android.os.Looper
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.model.ReaderModeData
import com.prof18.feedflow.core.utils.DispatcherProvider
import com.prof18.feedflow.shared.domain.audio.AudioPlaybackPositionRepository
import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [Build.VERSION_CODES.O])
class AudioPlaybackServiceTest {
    private val generator = TestSpeechGenerator(writeAudio = ::writeSilence)

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        startKoin {
            modules(
                module {
                    single<DispatcherProvider> {
                        object : DispatcherProvider {
                            override val main = Dispatchers.Main
                            override val io = Dispatchers.Unconfined
                            override val default = Dispatchers.Unconfined
                        }
                    }
                    single {
                        AndroidAudioPlayer(
                            context,
                            AudioPlaybackPositionRepository(MapSettings()),
                            generator,
                            speechText = { _, _ -> listOf("First", "Second") },
                        )
                    }
                },
            )
        }
    }

    @After
    fun tearDown() {
        stopKoin()
    }

    @Test
    fun `registers its session before any controller connects so playback can post a notification`() {
        val controller = Robolectric.buildService(AudioPlaybackService::class.java).create()
        try {
            val service = controller.get()
            assertEquals(1, service.sessions.size)
            assertTrue(service.isSessionAdded(service.sessions.single()))
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `dismissing the app while speech waits for its next segment keeps the service`() {
        val controller = Robolectric.buildService(AudioPlaybackService::class.java).create()
        try {
            val service = controller.get()
            val session = service.sessions.single()
            val audioPlayer = GlobalContext.get().get<AndroidAudioPlayer>()
            audioPlayer.playReaderSpeech(article, "Untitled")
            waitUntil("generation requested") { generator.generations.isNotEmpty() }
            generator.generations.single().emit(durationMs = 500)
            waitUntil("waiting for the next segment") {
                service.isPlaybackOngoing && session.player.playbackState == Player.STATE_BUFFERING &&
                    session.player.currentPosition >= 500
            }

            service.onTaskRemoved(null)
            assertTrue(session.player.playWhenReady)
            assertFalse(shadowOf(service).isStoppedBySelf)

            session.player.pause()
            waitUntil("paused") { !audioPlayer.state.value.isPlaying }
            service.onTaskRemoved(null)
            assertTrue(shadowOf(service).isStoppedBySelf)
        } finally {
            controller.destroy()
        }
    }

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
    )
}

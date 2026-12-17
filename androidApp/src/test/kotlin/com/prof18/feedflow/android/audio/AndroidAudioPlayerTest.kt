package com.prof18.feedflow.android.audio

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import androidx.media3.common.FlagSet
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.model.ReaderModeData
import com.prof18.feedflow.shared.domain.audio.AudioPlaybackPositionRepository
import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.lang.reflect.Proxy
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [Build.VERSION_CODES.O])
class AndroidAudioPlayerTest {
    private val dispatcher = StandardTestDispatcher()
    private lateinit var audio: AndroidAudioPlayer
    private lateinit var positions: AudioPlaybackPositionRepository
    private lateinit var fake: FakePlayer
    private var capturedSpeechTitle: String? = null

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        positions = AudioPlaybackPositionRepository(MapSettings())
        audio = AndroidAudioPlayer(ApplicationProvider.getApplicationContext(), positions, TestSpeechGenerator())
        fake = FakePlayer()
        audio.attach(fake.player)
    }

    @After
    fun tearDown() {
        audio.close()
        audio.detach()
        Dispatchers.resetMain()
    }

    @Test
    fun `speech preparation clears podcast player and saves podcast position`() = playerTest {
        val generator = TestSpeechGenerator()
        replaceAudioWithSpeechGenerator(generator)
        audio.playEpisode(episode("article"))
        fake.ready()
        fake.position = 18_000

        audio.playReaderSpeech(readerArticle(), "Untitled")
        runCurrent()

        val speech = requireNotNull(audio.state.value.episode)
        assertEquals(AudioSourceKind.SPEECH, speech.kind)
        assertTrue(audio.state.value.isPreparingSpeech)
        assertNull(fake.item)
        assertEquals(18_000, positions.getPosition("article"))
        assertEquals(listOf("prepared segment"), generator.requests.single().texts)
        generator.generations.single().emit()
        runCurrent()
        assertEquals(speech.playbackId, fake.item?.mediaId)
    }

    @Test
    fun `first segment plays while the rest is generated without a duration or seeking`() = playerTest {
        val generator = startTwoSegmentSpeech()

        generator.generations.single().emit(durationMs = 10_000)
        runCurrent()
        fake.ready()

        val state = audio.state.value
        assertFalse(state.isPreparingSpeech)
        assertTrue(state.isGeneratingSpeech)
        assertTrue(state.isPlaying)
        assertTrue(fake.playWhenReady)
        assertEquals(0, state.durationMs)
        assertFalse(state.canSeek)
    }

    @Test
    fun `prepared part of the article follows the text that has audio`() = playerTest {
        val generator = TestSpeechGenerator()
        replaceAudioWithSpeechGenerator(generator, texts = listOf("a".repeat(100), "b".repeat(300)))
        audio.playReaderSpeech(readerArticle(), "Untitled")
        runCurrent()
        assertEquals(0f, audio.state.value.preparedFraction)

        generator.generations.single().emit(durationMs = 10_000)
        runCurrent()

        assertEquals(0.25f, audio.state.value.preparedFraction)
    }

    @Test
    fun `playback that catches up with generation waits and continues with the next segment`() = playerTest {
        val generator = startTwoSegmentSpeech()
        generator.generations.single().emit(durationMs = 10_000)
        runCurrent()
        fake.ready()

        fake.end(positionMs = 10_000)
        assertTrue(audio.state.value.isLoading)
        assertTrue(audio.state.value.isPlaying)
        assertEquals(10_000, audio.state.value.positionMs)

        generator.generations.single().emit(durationMs = 10_000)
        runCurrent()
        fake.ready()
        fake.advanceTo(2_000)

        assertEquals(1, fake.index)
        assertTrue(fake.playWhenReady)
        assertFalse(audio.state.value.isLoading)
        assertEquals(12_000, audio.state.value.positionMs)
    }

    @Test
    fun `pausing while playback waits keeps the next segment paused`() = playerTest {
        val generator = startTwoSegmentSpeech()
        generator.generations.single().emit(durationMs = 10_000)
        runCurrent()
        fake.ready()
        fake.end(positionMs = 10_000)

        audio.togglePlayback()
        generator.generations.single().emit(durationMs = 10_000)
        runCurrent()
        fake.ready()

        assertEquals(1, fake.index)
        assertFalse(fake.playWhenReady)
        assertFalse(audio.state.value.isPlaying)
    }

    @Test
    fun `segment added just before the player reports its end is played and not skipped`() = playerTest {
        val generator = startTwoSegmentSpeech()
        generator.generations.single().emit(durationMs = 10_000)
        runCurrent()
        fake.ready()

        generator.generations.single().emit(durationMs = 10_000)
        generator.generations.single().complete()
        runCurrent()
        fake.end(positionMs = 10_000)

        assertEquals(1, fake.index)
        assertEquals(0, fake.position)
        assertTrue(audio.state.value.isPlaying)
        assertFalse(audio.state.value.failed)
    }

    @Test
    fun `finished generation publishes the article duration and seeks across segments`() = playerTest {
        val generator = startTwoSegmentSpeech()
        generator.generations.single().emit(durationMs = 10_000)
        generator.generations.single().emit(durationMs = 20_000)
        generator.generations.single().complete()
        runCurrent()
        fake.ready()

        assertEquals(30_000, audio.state.value.durationMs)
        assertTrue(audio.state.value.canSeek)
        assertFalse(audio.state.value.isGeneratingSpeech)

        audio.seek(14_000)

        assertEquals(1, fake.index)
        assertEquals(4_000, fake.position)
        assertEquals(14_000, audio.state.value.positionMs)
        assertEquals(14_000, positions.getPosition(speechId()))
    }

    @Test
    fun `saved position keeps preparing until its segment exists`() = playerTest {
        val playbackId = playAndForgetSpeechAt(positionMs = 14_000)

        val generator = startTwoSegmentSpeech()
        generator.generations.single().emit(durationMs = 10_000)
        runCurrent()
        assertTrue(audio.state.value.isPreparingSpeech)
        assertNull(fake.item)

        generator.generations.single().emit(durationMs = 10_000)
        runCurrent()

        assertFalse(audio.state.value.isPreparingSpeech)
        assertEquals(playbackId, fake.item?.mediaId)
        assertEquals(1, fake.index)
        assertEquals(4_000, fake.position)
    }

    @Test
    fun `saved position beyond the finished audio starts from the beginning`() = playerTest {
        playAndForgetSpeechAt(positionMs = 14_000)

        val generator = startTwoSegmentSpeech()
        generator.generations.single().emit(durationMs = 10_000)
        generator.generations.single().complete()
        runCurrent()

        assertFalse(audio.state.value.isPreparingSpeech)
        assertEquals(0, fake.index)
        assertEquals(0, fake.position)
        assertTrue(fake.playWhenReady)
    }

    @Test
    fun `partial failure appears when the audio runs out and retry continues after it`() = playerTest {
        val generator = startTwoSegmentSpeech()
        generator.generations.single().emit(durationMs = 10_000)
        runCurrent()
        fake.ready()
        generator.generations.single().fail()
        runCurrent()
        assertFalse(audio.state.value.failed)
        assertTrue(audio.state.value.isPlaying)

        fake.end(positionMs = 10_000)
        assertTrue(audio.state.value.failed)
        assertFalse(audio.state.value.isPlaying)

        audio.togglePlayback()
        runCurrent()
        assertFalse(audio.state.value.failed)
        assertTrue(audio.state.value.isPreparingSpeech)
        assertEquals(1, generator.requests.last().firstIndex)
        assertEquals(1, generator.directories.size)
        assertTrue(File(generator.directories.single(), "segment-0.wav").isFile)

        generator.generations.last().emit(durationMs = 10_000)
        runCurrent()
        assertEquals(1, fake.index)
        assertEquals(0, fake.position)
        assertTrue(fake.playWhenReady)
    }

    @Test
    fun `retry completes when the remaining text has no audio instead of replaying the article`() = playerTest {
        val generator = startTwoSegmentSpeech()
        generator.generations.single().emit(durationMs = 10_000)
        runCurrent()
        fake.ready()
        generator.generations.single().fail()
        runCurrent()
        fake.end(positionMs = 10_000)
        audio.togglePlayback()
        runCurrent()

        generator.generations.last().complete()
        runCurrent()

        assertFalse(audio.state.value.isPreparingSpeech)
        assertFalse(audio.state.value.isPlaying)
        assertFalse(audio.state.value.failed)
        assertEquals(0, positions.getPosition(speechId()))
        assertEquals(Player.STATE_ENDED, fake.playbackState)
    }

    @Test
    fun `failure before the saved position keeps it as the target after retry`() = playerTest {
        playAndForgetSpeechAt(positionMs = 14_000)
        val generator = startTwoSegmentSpeech()
        generator.generations.single().emit(durationMs = 10_000)
        generator.generations.single().fail()
        runCurrent()
        assertTrue(audio.state.value.failed)
        assertNull(fake.item)

        audio.togglePlayback()
        runCurrent()
        assertTrue(audio.state.value.isPreparingSpeech)
        generator.generations.last().emit(durationMs = 10_000)
        runCurrent()

        assertEquals(1, fake.index)
        assertEquals(4_000, fake.position)
    }

    @Test
    fun `waiting player completes when generation ends without another segment`() = playerTest {
        val generator = startTwoSegmentSpeech()
        generator.generations.single().emit(durationMs = 10_000)
        runCurrent()
        fake.ready()
        fake.end(positionMs = 10_000)

        generator.generations.single().complete()
        runCurrent()

        assertFalse(audio.state.value.isPlaying)
        assertFalse(audio.state.value.isLoading)
        assertEquals(0, audio.state.value.positionMs)
        audio.togglePlayback()
        assertEquals(0, fake.index)
        assertEquals(0, fake.position)
        assertTrue(fake.playWhenReady)
    }

    @Test
    fun `waiting player fails when generation fails`() = playerTest {
        val generator = startTwoSegmentSpeech()
        generator.generations.single().emit(durationMs = 10_000)
        runCurrent()
        fake.ready()
        fake.end(positionMs = 10_000)

        generator.generations.single().fail()
        runCurrent()

        assertTrue(audio.state.value.failed)
        assertFalse(audio.state.value.isPlaying)
        assertFalse(audio.state.value.isLoading)
    }

    @Test
    fun `position at the end of the generated audio survives closing the player`() = playerTest {
        val generator = startTwoSegmentSpeech()
        generator.generations.single().emit(durationMs = 10_000)
        runCurrent()
        fake.ready()
        val playbackId = speechId()
        fake.end(positionMs = 10_000)

        audio.close()

        assertEquals(10_000, positions.getPosition(playbackId))
        assertFalse(generator.directories.single().exists())
    }

    @Test
    fun `starting a podcast drops an unfinished track and saves the article position`() = playerTest {
        val generator = startTwoSegmentSpeech()
        generator.generations.single().emit(durationMs = 10_000)
        generator.generations.single().emit(durationMs = 10_000)
        runCurrent()
        fake.ready()
        val playbackId = speechId()
        fake.index = 1
        fake.advanceTo(3_000)

        audio.playEpisode(episode("podcast"))

        assertEquals("podcast", fake.item?.mediaId)
        assertEquals(13_000, positions.getPosition(playbackId))
        assertFalse(generator.directories.single().exists())
        assertFalse(audio.state.value.isGeneratingSpeech)
    }

    @Test
    fun `player error in a finished track retries at the same position without generating`() = playerTest {
        val generator = startTwoSegmentSpeech()
        generator.generations.single().emit(durationMs = 10_000)
        generator.generations.single().emit(durationMs = 10_000)
        generator.generations.single().complete()
        runCurrent()
        fake.ready()
        fake.index = 1
        fake.advanceTo(5_000)

        fake.fail()
        assertTrue(audio.state.value.failed)
        audio.togglePlayback()
        runCurrent()

        assertFalse(audio.state.value.failed)
        assertEquals(1, generator.requests.size)
        assertEquals(1, fake.index)
        assertEquals(5_000, fake.position)
        assertTrue(fake.playWhenReady)
    }

    @Test
    fun `refused service start fails visibly and retry recovers`() = playerTest {
        val generator = TestSpeechGenerator()
        val context = RefusingServiceContext(ApplicationProvider.getApplicationContext())
        replaceAudioWithSpeechGenerator(generator, texts = listOf("First", "Second"), context = context)
        audio.detach()
        audio.playReaderSpeech(readerArticle(), "Untitled")
        runCurrent()
        generator.generations.single().emit(durationMs = 10_000)
        runCurrent()

        assertTrue(audio.state.value.failed)
        assertFalse(audio.state.value.isPlaying)
        assertFalse(audio.state.value.isGeneratingSpeech)

        context.refuses = false
        audio.togglePlayback()
        runCurrent()
        audio.attach(fake.player)

        assertFalse(audio.state.value.failed)
        assertEquals(speechId(), fake.item?.mediaId)
        assertTrue(fake.playWhenReady)
        assertEquals(1, generator.requests.last().firstIndex)
    }

    @Test
    fun `retry without any segment prepares again and starts the service only with audio`() = playerTest {
        val generator = TestSpeechGenerator()
        val context = RefusingServiceContext(ApplicationProvider.getApplicationContext()).apply { refuses = false }
        replaceAudioWithSpeechGenerator(generator, texts = listOf("First", "Second"), context = context)
        audio.detach()
        audio.playReaderSpeech(readerArticle(), "Untitled")
        runCurrent()
        generator.generations.single().fail()
        runCurrent()
        assertTrue(audio.state.value.failed)
        generator.directories.single().deleteRecursively()

        audio.togglePlayback()
        runCurrent()
        assertTrue(audio.state.value.isPreparingSpeech)
        assertTrue(generator.requests.last().directory.isDirectory)
        assertEquals(0, context.startedServices)

        generator.generations.last().emit(durationMs = 10_000)
        runCurrent()
        assertFalse(audio.state.value.isPreparingSpeech)
        assertEquals(1, context.startedServices)
    }

    @Test
    fun `listen while preparing closes the player`() = playerTest {
        val generator = startTwoSegmentSpeech()

        audio.playReaderSpeech(readerArticle(), "Untitled")
        generator.generations.single().emit()
        runCurrent()

        assertNull(audio.state.value.episode)
        assertNull(fake.item)
        assertFalse(generator.directories.single().exists())
    }

    @Test
    fun `pause during speech generation prevents autoplay when the first segment is ready`() = playerTest {
        val generator = startTwoSegmentSpeech()
        assertTrue(audio.state.value.isPreparingSpeech)
        audio.pause()
        generator.generations.single().emit()
        runCurrent()

        assertFalse(audio.state.value.isPreparingSpeech)
        assertFalse(audio.state.value.isPlaying)
        assertFalse(fake.playWhenReady)
        assertEquals(speechId(), fake.item?.mediaId)
    }

    @Test
    fun `prepared speech has its own playback identity from podcast for same article`() = playerTest {
        replaceAudioWithSpeechGenerator(TestSpeechGenerator(automatic = true))

        audio.playReaderSpeech(readerArticle(), "Untitled")
        runCurrent()
        fake.ready()

        val speech = requireNotNull(audio.state.value.episode)
        assertEquals(AudioSourceKind.SPEECH, speech.kind)
        assertTrue(speech.playbackId.startsWith("speech:article:"))
        assertFalse(speech.playbackId == episode("article").playbackId)
        assertEquals(speech.playbackId, fake.item?.mediaId)
    }

    @Test
    fun `missing title uses episode label only for display and preserves raw speech title`() = playerTest {
        replaceAudioWithSpeechGenerator(TestSpeechGenerator(automatic = true))
        audio.playReaderSpeech(readerArticle(title = null), "Audio episode")
        runCurrent()
        assertEquals("Audio episode", audio.state.value.episode?.title)
        assertNull(capturedSpeechTitle)
        assertTrue(audio.isSpeechFor(readerArticle(title = null)))
    }

    @Test
    fun `missing and blank titles have separate speech identities`() = playerTest {
        replaceAudioWithSpeechGenerator(TestSpeechGenerator(automatic = true))
        audio.playReaderSpeech(readerArticle(title = null), "Audio episode")
        val missingId = audio.state.value.episode?.playbackId
        audio.playReaderSpeech(readerArticle(title = ""), "Audio episode")
        assertEquals("Audio episode", audio.state.value.episode?.title)
        assertFalse(missingId == audio.state.value.episode?.playbackId)
        runCurrent()
        assertEquals("", capturedSpeechTitle)
    }

    @Test
    fun `changing article language forwards the hint and replaces cached speech`() = playerTest {
        val generator = TestSpeechGenerator(automatic = true)
        replaceAudioWithSpeechGenerator(generator)
        val italian = readerArticle().copy(languageTag = "it-IT")
        audio.playReaderSpeech(italian, "Untitled")
        runCurrent()
        val originalId = audio.state.value.episode?.playbackId
        val english = italian.copy(languageTag = "en-US")
        audio.playReaderSpeech(english, "Untitled")
        runCurrent()
        assertEquals(listOf("it-IT", "en-US"), generator.requests.map { it.languageTag })
        assertFalse(originalId == audio.state.value.episode?.playbackId)
        assertFalse(generator.directories.first().exists())
        assertFalse(audio.isSpeechFor(italian))
        assertTrue(audio.isSpeechFor(english))
    }

    @Test
    fun `cached speech resumes saved position after switching to podcast for same article`() = playerTest {
        val generator = TestSpeechGenerator(automatic = true)
        replaceAudioWithSpeechGenerator(generator)

        audio.playReaderSpeech(readerArticle(), "Untitled")
        runCurrent()
        fake.ready()
        audio.seek(14_000)
        val speechPlaybackId = speechId()
        assertEquals(14_000, positions.getPosition(speechPlaybackId))

        audio.playEpisode(episode("article"))
        fake.ready()
        assertEquals("article", fake.item?.mediaId)
        val speechStates = mutableListOf<AudioPlaybackState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            audio.state.filter { it.episode?.playbackId == speechPlaybackId }.toList(speechStates)
        }
        audio.playReaderSpeech(readerArticle(), "Untitled")

        val first = speechStates.first()
        assertEquals(90_000, first.durationMs)
        assertEquals(14_000, first.positionMs)
        assertEquals(1, generator.requests.size)
        assertEquals(speechPlaybackId, fake.item?.mediaId)
        assertEquals(14_000, fake.position)
        assertTrue(fake.playWhenReady)
    }

    @Test
    fun `close cancels pending speech and a late segment is ignored`() = playerTest {
        val generator = TestSpeechGenerator(ignoresCancellation = true)
        replaceAudioWithSpeechGenerator(generator)

        audio.playReaderSpeech(readerArticle(), "Untitled")
        runCurrent()
        audio.close()
        generator.generations.single().emit()
        generator.generations.single().complete()
        runCurrent()

        assertNull(audio.state.value.episode)
        assertNull(fake.item)
        assertFalse(generator.directories.single().exists())
    }

    @Test
    fun `service detach during preparation ignores a late segment and deletes its directory`() = playerTest {
        val generator = TestSpeechGenerator(ignoresCancellation = true)
        replaceAudioWithSpeechGenerator(generator)

        audio.playReaderSpeech(readerArticle(), "Untitled")
        runCurrent()
        audio.detach(fake.player)
        generator.generations.single().emit()
        generator.generations.single().complete()
        runCurrent()

        assertNull(audio.state.value.episode)
        assertNull(fake.item)
        assertFalse(generator.directories.single().exists())
    }

    @Test
    fun `service detach deletes cached speech and preserves its saved position`() = playerTest {
        val generator = TestSpeechGenerator(automatic = true)
        replaceAudioWithSpeechGenerator(generator)

        audio.playReaderSpeech(readerArticle(), "Untitled")
        runCurrent()
        fake.ready()
        val playbackId = speechId()
        audio.seek(14_000)

        audio.detach(fake.player)

        assertFalse(generator.directories.single().exists())
        assertEquals(14_000, positions.getPosition(playbackId))
        assertNull(audio.state.value.episode)
        assertNull(fake.item)
    }

    @Test
    fun `stale service detach does not cancel speech prepared by replacement player`() = playerTest {
        val generator = TestSpeechGenerator()
        replaceAudioWithSpeechGenerator(generator)
        val oldPlayer = fake.player
        audio.detach(oldPlayer)

        val nextPlayer = FakePlayer()
        fake = nextPlayer
        audio.attach(nextPlayer.player)
        audio.playReaderSpeech(readerArticle(), "Untitled")
        runCurrent()
        audio.detach(oldPlayer)
        generator.generations.single().emit()
        runCurrent()

        assertEquals(AudioSourceKind.SPEECH, audio.state.value.episode?.kind)
        assertEquals(speechId(), nextPlayer.item?.mediaId)
        assertTrue(generator.directories.single().exists())
    }

    @Test
    fun `replacement speech cancels old generation and ignores late output`() = playerTest {
        val generator = TestSpeechGenerator(ignoresCancellation = true)
        replaceAudioWithSpeechGenerator(generator)

        audio.playReaderSpeech(readerArticle(), "Untitled")
        runCurrent()
        audio.playReaderSpeech(readerArticle(content = "Replacement article body."), "Untitled")
        runCurrent()
        generator.generations.first().emit()
        generator.generations.first().complete()
        runCurrent()
        assertTrue(audio.state.value.isPreparingSpeech)
        assertNull(fake.item)

        generator.generations.last().emit()
        runCurrent()

        assertEquals(2, generator.requests.size)
        assertEquals(speechId(), fake.item?.mediaId)
        assertFalse(generator.directories.first().exists())
        assertTrue(generator.directories.last().exists())
    }

    @Test
    fun `failed speech with a deleted file prepares again and restores saved position`() = playerTest {
        val generator = TestSpeechGenerator(automatic = true)
        replaceAudioWithSpeechGenerator(generator)

        audio.playReaderSpeech(readerArticle(), "Untitled")
        runCurrent()
        fake.ready()
        audio.seek(14_000)
        val playbackId = speechId()
        assertTrue(File(generator.directories.single(), "segment-0.wav").delete())

        fake.fail()
        audio.togglePlayback()
        runCurrent()

        assertEquals(listOf(0, 0), generator.requests.map { it.firstIndex })
        assertFalse(generator.directories.first().exists())
        assertTrue(generator.directories.last().exists())
        assertEquals(playbackId, fake.item?.mediaId)
        assertEquals(14_000, fake.position)
        assertEquals(14_000, positions.getPosition(playbackId))
    }

    @Test
    fun `public podcast playback rejects speech file episodes`() {
        val injectedFile = File(
            ApplicationProvider.getApplicationContext<Application>().cacheDir,
            "reader-speech-${UUID.randomUUID()}/speech.mp3",
        )
        audio.playEpisode(
            AudioEpisode(
                itemId = "article",
                url = injectedFile.toURI().toString(),
                title = "Injected speech",
                feedName = null,
                artworkUrl = null,
                kind = AudioSourceKind.SPEECH,
                contentKey = "injected",
            ),
        )

        assertNull(audio.state.value.episode)
        assertNull(fake.item)
    }

    @Test
    fun `restores progress without overwriting it during preparation`() {
        positions.savePosition("a", 12_000)
        audio.playEpisode(episode("a"))
        assertEquals(12_000, fake.position)
        fake.position = 0
        audio.pause()
        assertEquals(12_000, positions.getPosition("a"))
        fake.position = 12_000
        fake.ready()
        assertEquals(12_000, audio.state.value.positionMs)
    }

    @Test
    fun `same episode toggles and replacement saves the preceding identity`() {
        audio.playEpisode(episode("a"))
        fake.ready()
        fake.position = 17_000
        audio.playEpisode(episode("a"))
        assertFalse(fake.playWhenReady)
        assertEquals(17_000, positions.getPosition("a"))
        audio.playEpisode(episode("a"))
        assertTrue(fake.playWhenReady)
        assertEquals(1, fake.replacements)
        positions.savePosition("b", 31_000)
        audio.playEpisode(episode("b"))
        assertEquals("b", audio.state.value.episode?.itemId)
        assertEquals(31_000, fake.position)
        assertEquals(17_000, positions.getPosition("a"))
        audio.pause()
        assertEquals(31_000, positions.getPosition("b"))
    }

    @Test
    fun `rotated enclosure for the same episode reloads the new URL and keeps progress`() {
        val original = episode("a")
        audio.playEpisode(original)
        fake.ready()
        fake.position = 17_000
        val rotated = original.copy(url = "HTTPS://example.com/a.mp3?token=New%2BToken&part=1")
        audio.playEpisode(rotated)
        assertEquals(2, fake.replacements)
        assertEquals(
            "https://example.com/a.mp3?token=New%2BToken&part=1",
            fake.item?.localConfiguration?.uri.toString(),
        )
        assertEquals(17_000, fake.position)
        assertEquals(rotated.url, audio.state.value.episode?.url)
    }

    @Test
    fun `seek close and service destruction preserve progress`() {
        audio.playEpisode(episode("a"))
        fake.ready()
        audio.seek(23_000)
        assertEquals(23_000, positions.getPosition("a"))
        fake.position = 24_000
        audio.close()
        assertNull(audio.state.value.episode)
        assertNull(fake.item)
        assertEquals(24_000, positions.getPosition("a"))
        audio.attach(fake.player)
        audio.playEpisode(episode("a"))
        fake.ready()
        fake.position = 25_000
        audio.detach()
        assertEquals(25_000, positions.getPosition("a"))
        assertNull(audio.state.value.episode)
    }

    @Test
    fun `podcast seek and replay stay on the episode when a controller queued another item before it`() {
        audio.playEpisode(episode("a"))
        fake.ready()
        fake.insertFirst(MediaItem.Builder().setMediaId("other").build())

        audio.seek(23_000)
        assertEquals("a", fake.item?.mediaId)
        assertEquals(23_000, fake.position)

        fake.end()
        audio.togglePlayback()
        assertEquals("a", fake.item?.mediaId)
        assertEquals(0, fake.position)
    }

    @Test
    fun `completion clears progress and replay starts at zero`() {
        audio.playEpisode(episode("a"))
        fake.ready()
        audio.seek(23_000)
        fake.end()
        assertEquals(0, positions.getPosition("a"))
        assertEquals(0, audio.state.value.positionMs)
        assertFalse(audio.state.value.isPlaying)
        audio.togglePlayback()
        assertEquals(0, fake.position)
        assertTrue(fake.playWhenReady)
    }

    @Test
    fun `saves periodically even without player callbacks`() = runTest(dispatcher) {
        audio.playEpisode(episode("a"))
        fake.ready()
        runCurrent()
        fake.position = 21_000
        advanceTimeBy(5000)
        runCurrent()
        assertEquals(21_000, positions.getPosition("a"))
        assertEquals(21_000, audio.state.value.positionMs)
        audio.detach()
    }

    @Test
    fun `failure stops playback saves progress and allows a retry`() {
        audio.playEpisode(episode("a"))
        fake.ready()
        fake.position = 11_000
        fake.fail()
        assertTrue(audio.state.value.failed)
        assertFalse(audio.state.value.isPlaying)
        assertEquals(11_000, positions.getPosition("a"))
        audio.togglePlayback()
        assertFalse(audio.state.value.failed)
        assertTrue(fake.playWhenReady)
        assertEquals(11_000, fake.position)
    }

    @Test
    fun `closing before service creation cancels pending playback`() {
        audio.detach()
        audio.playEpisode(episode("a"))
        audio.close()
        audio.attach(fake.player)
        assertNull(fake.item)
        assertNull(audio.state.value.episode)
    }

    @Test
    fun `pending dock pause prevents autoplay on attachment and resume keeps saved progress`() {
        positions.savePosition("a", 12_000)
        audio.detach()
        audio.playEpisode(episode("a"))
        assertTrue(audio.state.value.isPlaying)
        audio.togglePlayback()
        assertFalse(audio.state.value.isPlaying)
        audio.attach(fake.player)
        assertEquals("a", fake.item?.mediaId)
        assertFalse(fake.playWhenReady)
        assertEquals(12_000, fake.position)
        audio.togglePlayback()
        assertTrue(fake.playWhenReady)
        assertEquals(1, fake.replacements)
        assertEquals(12_000, fake.position)
    }

    @Test
    fun `same episode card cancels pending play before attachment`() {
        audio.detach()
        audio.playEpisode(episode("a"))
        audio.playEpisode(episode("a"))
        assertFalse(audio.state.value.isPlaying)
        audio.attach(fake.player)
        assertFalse(fake.playWhenReady)
        assertEquals(1, fake.replacements)
    }

    @Test
    fun `direct pause before attachment prevents autoplay`() {
        audio.detach()
        audio.playEpisode(episode("a"))
        audio.pause()
        audio.attach(fake.player)
        assertEquals("a", fake.item?.mediaId)
        assertFalse(fake.playWhenReady)
        assertFalse(audio.state.value.isPlaying)
    }

    @Test
    fun `retained service player reattaches for a new episode after close`() {
        audio.playEpisode(episode("a"))
        audio.close()
        positions.savePosition("b", 31_000)
        audio.playEpisode(episode("b"))
        audio.attach(fake.player)
        assertEquals("b", fake.item?.mediaId)
        assertEquals(31_000, fake.position)
        assertTrue(fake.playWhenReady)
        assertEquals(2, fake.replacements)
        audio.attach(fake.player)
        assertEquals(1, fake.listenerCount)
        assertEquals(2, fake.replacements)
    }

    @Test
    fun `attaching the same player twice starts only one ticker`() = runTest(dispatcher) {
        audio.playEpisode(episode("a"))
        fake.ready()
        audio.attach(fake.player)
        runCurrent()
        val readsBeforeTick = fake.positionReads
        advanceTimeBy(1000)
        runCurrent()
        assertEquals(1, fake.listenerCount)
        assertEquals(1, fake.positionReads - readsBeforeTick)
        audio.detach()
    }

    @Test
    fun `outgoing service destruction cannot detach a replacement player`() {
        audio.playEpisode(episode("a"))
        audio.close()
        val nextPlayer = FakePlayer()
        audio.attach(nextPlayer.player)
        audio.playEpisode(episode("b"))
        audio.detach(fake.player)
        assertEquals("b", audio.state.value.episode?.itemId)
        assertTrue(nextPlayer.playWhenReady)
    }

    @Test
    fun `speed changes while paused do not start playback and resume uses selected speed`() {
        audio.playEpisode(episode("a"))
        fake.ready()
        audio.pause()
        AudioPlaybackSpeed.entries.forEach { speed ->
            audio.setPlaybackSpeed(speed)
            assertEquals(speed.rate, fake.speed)
            assertEquals(speed, audio.state.value.playbackSpeed)
            assertFalse(fake.playWhenReady)
        }
        audio.togglePlayback()
        assertTrue(fake.playWhenReady)
        assertEquals(AudioPlaybackSpeed.DOUBLE.rate, fake.speed)
    }

    @Test
    fun `speed changes while playing preserve progress and survive replacement and close`() {
        audio.playEpisode(episode("a"))
        fake.ready()
        fake.position = 17_000
        audio.setPlaybackSpeed(AudioPlaybackSpeed.ONE_AND_HALF)
        assertTrue(fake.playWhenReady)
        assertEquals(17_000, fake.position)
        assertEquals(AudioPlaybackSpeed.ONE_AND_HALF.rate, fake.speed)
        audio.playEpisode(episode("b"))
        assertEquals(AudioPlaybackSpeed.ONE_AND_HALF, audio.state.value.playbackSpeed)
        audio.close()
        audio.playEpisode(episode("a"))
        val replacement = FakePlayer()
        audio.attach(replacement.player)
        assertEquals(AudioPlaybackSpeed.ONE_AND_HALF.rate, replacement.speed)
        assertEquals(AudioPlaybackSpeed.ONE_AND_HALF, audio.state.value.playbackSpeed)
    }

    @Test
    fun `speed selected before attachment applies without cancelling pending pause`() {
        audio.detach()
        audio.playEpisode(episode("a"))
        audio.pause()
        audio.setPlaybackSpeed(AudioPlaybackSpeed.HALF)
        audio.attach(fake.player)
        assertEquals(AudioPlaybackSpeed.HALF.rate, fake.speed)
        assertFalse(fake.playWhenReady)
    }

    private fun episode(id: String) = AudioEpisode(id, "https://example.com/$id.mp3", id, "Feed", null)

    private fun playerTest(block: suspend TestScope.() -> Unit) = runTest(dispatcher) {
        try {
            block()
        } finally {
            audio.close()
        }
    }

    private fun readerArticle(content: String = "Article body.", title: String? = "Article title") = ReaderModeData(
        id = FeedItemId("article"),
        title = title,
        content = content,
        url = "https://example.com/article",
        baseUrl = "https://example.com/",
        fontSize = 16,
        lineHeight = 0,
        isBookmarked = false,
        siteName = "Example Feed",
    )

    private fun replaceAudioWithSpeechGenerator(
        generator: TestSpeechGenerator,
        texts: List<String> = listOf("prepared segment"),
        context: Context = ApplicationProvider.getApplicationContext(),
    ) {
        audio.close()
        audio = AndroidAudioPlayer(
            context = context,
            positions = positions,
            speechGenerator = generator,
            speechText = { title, _ ->
                capturedSpeechTitle = title
                texts
            },
        )
        fake = FakePlayer()
        audio.attach(fake.player)
    }

    private fun TestScope.startTwoSegmentSpeech(): TestSpeechGenerator {
        val generator = TestSpeechGenerator()
        replaceAudioWithSpeechGenerator(generator, texts = listOf("First", "Second"))
        audio.playReaderSpeech(readerArticle(), "Untitled")
        runCurrent()
        return generator
    }

    /** Leaves a saved position without any cached audio, as after the player was closed. */
    private fun TestScope.playAndForgetSpeechAt(positionMs: Long): String {
        replaceAudioWithSpeechGenerator(TestSpeechGenerator(automatic = true))
        audio.playReaderSpeech(readerArticle(), "Untitled")
        runCurrent()
        fake.ready()
        audio.seek(positionMs)
        return speechId().also { audio.close() }
    }

    private fun speechId(): String = requireNotNull(audio.state.value.episode).playbackId

    private class RefusingServiceContext(base: Context) : ContextWrapper(base) {
        var refuses = true
        var startedServices = 0
            private set

        override fun startService(service: Intent?): ComponentName? {
            if (refuses) throw IllegalStateException("Not allowed to start service")
            startedServices++
            return null
        }
    }

    private class FakePlayer {
        private val listeners = mutableListOf<Player.Listener>()
        private val items = mutableListOf<MediaItem>()
        var index = 0
        val item get() = items.getOrNull(index)
        var position = 0L
        var playWhenReady = false
        var speed = 1f
        var playbackState = Player.STATE_IDLE
        var replacements = 0
        val listenerCount get() = listeners.size
        var positionReads = 0
            private set
        private var error: PlaybackException? = null
        val player = Proxy.newProxyInstance(
            Player::class.java.classLoader,
            arrayOf(Player::class.java),
        ) { _, method, args ->
            when (method.name) {
                "addListener" -> listeners.add(args!![0] as Player.Listener)
                "removeListener" -> listeners.remove(args!![0] as Player.Listener)
                "getCurrentMediaItem" -> item
                "getCurrentMediaItemIndex" -> index
                "getMediaItemCount" -> items.size
                "getCurrentPosition" -> {
                    positionReads++
                    position
                }
                "getDuration" -> 90_000L
                "getPlayWhenReady" -> playWhenReady
                "setPlaybackSpeed" -> speed = args!![0] as Float
                "getPlaybackState" -> playbackState
                "getPlayerError" -> error
                "isCurrentMediaItemSeekable" -> true
                "setRepeatMode", "setShuffleModeEnabled" -> Unit
                "setMediaItem" -> {
                    replacements++
                    setItems(listOf(args!![0] as MediaItem), startIndex = 0, startPosition = args[1] as Long)
                }
                "setMediaItems" -> {
                    replacements++
                    @Suppress("UNCHECKED_CAST")
                    setItems(args!![0] as List<MediaItem>, args[1] as Int, args[2] as Long)
                }
                "addMediaItem" -> {
                    items += args!![0] as MediaItem
                    emit(Player.EVENT_TIMELINE_CHANGED)
                }
                "prepare" -> {
                    error = null
                    playbackState = Player.STATE_BUFFERING
                    emit(Player.EVENT_PLAYBACK_STATE_CHANGED)
                }
                "play", "pause" -> {
                    playWhenReady = method.name == "play"
                    emit(Player.EVENT_PLAY_WHEN_READY_CHANGED)
                }
                "seekTo" -> {
                    if (args!!.size == 2) index = args[0] as Int
                    position = args.last() as Long
                    if (playbackState == Player.STATE_ENDED) playbackState = Player.STATE_BUFFERING
                    emit(Player.EVENT_POSITION_DISCONTINUITY)
                }
                "stop" -> {
                    playbackState = Player.STATE_IDLE
                    playWhenReady = false
                    emit(Player.EVENT_PLAYBACK_STATE_CHANGED)
                }
                "clearMediaItems" -> {
                    items.clear()
                    index = 0
                }
                else -> error("Unexpected Player call: ${method.name}")
            }
        } as Player

        fun ready() {
            playbackState = Player.STATE_READY
            emit(Player.EVENT_PLAYBACK_STATE_CHANGED)
        }

        fun insertFirst(newItem: MediaItem) {
            items.add(0, newItem)
            index++
            emit(Player.EVENT_TIMELINE_CHANGED)
        }

        fun advanceTo(positionMs: Long) {
            position = positionMs
            emit(Player.EVENT_IS_PLAYING_CHANGED)
        }

        fun end(positionMs: Long = 90_000) {
            playbackState = Player.STATE_ENDED
            position = positionMs
            emit(Player.EVENT_PLAYBACK_STATE_CHANGED)
        }

        fun fail() {
            error = PlaybackException("Failed", null, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
            listeners.toList().forEach { it.onPlayerError(requireNotNull(error)) }
        }

        private fun setItems(newItems: List<MediaItem>, startIndex: Int, startPosition: Long) {
            items.clear()
            items += newItems
            index = startIndex
            position = startPosition
            if (playbackState == Player.STATE_ENDED) playbackState = Player.STATE_BUFFERING
            emit(Player.EVENT_POSITION_DISCONTINUITY)
        }

        private fun emit(event: Int) {
            val events = Player.Events(FlagSet.Builder().add(event).build())
            listeners.toList().forEach { it.onEvents(player, events) }
        }
    }
}

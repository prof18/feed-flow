package com.prof18.feedflow.android.audio

import android.app.Application
import android.os.Build
import android.speech.tts.TextToSpeech
import androidx.test.core.app.ApplicationProvider
import com.prof18.feedflow.core.utils.DispatcherProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowTextToSpeech
import java.io.File
import java.io.RandomAccessFile

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [Build.VERSION_CODES.O])
class AndroidSpeechAudioGeneratorTest {
    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `declared language is configured once before all segments`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val fake = FakeSpeechEngine()
        var detectorCalls = 0
        val generator = AndroidSpeechAudioGenerator(
            context,
            testDispatchers(ioDispatcher = UnconfinedTestDispatcher(testScheduler)),
            fake.factory(),
            SpeechLanguageDetector {
                detectorCalls++
                "fr"
            },
        )

        val output = generator.generateAll(listOf("Ciao", "Buongiorno"), languageTag = "it-IT")

        try {
            assertEquals(listOf("it-IT"), fake.configuredLanguages)
            assertEquals(0, detectorCalls)
            assertEquals(listOf("Ciao", "Buongiorno"), fake.segments)
        } finally {
            output.deleteRecursively()
        }
    }

    @Test
    fun `detected language is used when no language is declared`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val fake = FakeSpeechEngine()
        val generator = AndroidSpeechAudioGenerator(
            context,
            testDispatchers(ioDispatcher = UnconfinedTestDispatcher(testScheduler)),
            fake.factory(),
            SpeechLanguageDetector { "es" },
        )

        val output = generator.generateAll(listOf("Hola"))

        try {
            assertEquals(listOf("es"), fake.configuredLanguages)
        } finally {
            output.deleteRecursively()
        }
    }

    @Test
    fun `unsupported declared language fails and closes the engine`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val fake = FakeSpeechEngine().apply { supportsLanguage = false }
        val generator = AndroidSpeechAudioGenerator(
            context,
            testDispatchers(ioDispatcher = UnconfinedTestDispatcher(testScheduler)),
            fake.factory(),
            SpeechLanguageDetector { error("Declared language must bypass detection") },
        )

        expectFailure<IllegalStateException> { generator.generateAll(listOf("Ciao"), languageTag = "it") }

        assertEquals(listOf("it"), fake.configuredLanguages)
        assertEquals(1, fake.closeCount)
        assertTrue(speechFiles(context).isEmpty())
    }

    @Test
    fun `native initialization uses the injected main dispatcher`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val fake = FakeSpeechEngine()
        val generator = AndroidSpeechAudioGenerator(
            context,
            testDispatchers(
                ioDispatcher = UnconfinedTestDispatcher(testScheduler),
                mainDispatcher = StandardTestDispatcher(testScheduler),
            ),
            fake.factory(),
        )
        val generation = async(start = CoroutineStart.UNDISPATCHED) { generator.generateAll(listOf("Article")) }

        assertEquals(0, fake.createCount)
        runCurrent()
        val output = generation.await()
        try {
            assertEquals(1, fake.createCount)
            assertEquals(1, fake.closeCount)
            assertTrue(output.isDirectory)
        } finally {
            output.deleteRecursively()
        }
    }

    private fun testDispatchers(
        ioDispatcher: CoroutineDispatcher,
        mainDispatcher: CoroutineDispatcher = Dispatchers.Main,
    ): DispatcherProvider = object : DispatcherProvider {
        override val main = mainDispatcher
        override val io = ioDispatcher
        override val default = ioDispatcher
    }

    @Test
    fun `first generation removes speech orphans and preserves unrelated cache children`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val orphan = File(context.cacheDir, "reader-speech-orphan").apply { mkdirs() }
        val unrelated = File(context.cacheDir, "reader-cache-data").apply { mkdirs() }
        val generator = AndroidSpeechAudioGenerator(
            context,
            testDispatchers(ioDispatcher = UnconfinedTestDispatcher(testScheduler)),
            FakeSpeechEngine().factory(),
        )
        try {
            val output = generator.generateAll(listOf("Article"))

            assertFalse(orphan.exists())
            assertTrue(unrelated.isDirectory)
            assertTrue(output.isDirectory)
            output.deleteRecursively()
        } finally {
            unrelated.deleteRecursively()
        }
    }

    @Test
    fun `later generation on same generator preserves prior cached output`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val generator = AndroidSpeechAudioGenerator(
            context,
            testDispatchers(ioDispatcher = UnconfinedTestDispatcher(testScheduler)),
            FakeSpeechEngine().factory(),
        )

        val firstOutput = generator.generateAll(listOf("First"))
        val secondOutput = generator.generateAll(listOf("Second"))

        try {
            assertEquals(1, firstOutput.list()?.size)
            assertEquals(1, secondOutput.list()?.size)
            assertFalse(firstOutput == secondOutput)
        } finally {
            firstOutput.deleteRecursively()
            secondOutput.deleteRecursively()
        }
    }

    @Test
    fun `empty and overlong UTF16 segments fail before native initialization`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val fake = FakeSpeechEngine()
        val generator = AndroidSpeechAudioGenerator(
            context,
            testDispatchers(ioDispatcher = UnconfinedTestDispatcher(testScheduler)),
            fake.factory(),
        )

        expectFailure<IllegalArgumentException> { generator.generateAll(emptyList()) }
        expectFailure<IllegalArgumentException> { generator.generateAll(listOf("a".repeat(501))) }
        assertEquals(0, fake.createCount)
    }

    @Test
    fun `synthesis failure closes engine and leaves no file`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val fake = FakeSpeechEngine().apply { failSynthesis = true }
        val generator = AndroidSpeechAudioGenerator(
            context,
            testDispatchers(ioDispatcher = UnconfinedTestDispatcher(testScheduler)),
            fake.factory(),
        )

        expectFailure<IllegalStateException> { generator.generateAll(listOf("Article")) }

        assertEquals(1, fake.closeCount)
        assertTrue(speechFiles(context).isEmpty())
    }

    @Test
    fun `native initialization error closes engine`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val fake = FakeSpeechEngine().apply { initializationStatus = android.speech.tts.TextToSpeech.ERROR }
        val generator = AndroidSpeechAudioGenerator(
            context,
            testDispatchers(ioDispatcher = UnconfinedTestDispatcher(testScheduler)),
            fake.factory(),
        )

        expectFailure<IllegalStateException> { generator.generateAll(listOf("Article")) }

        assertEquals(1, fake.closeCount)
        assertTrue(speechFiles(context).isEmpty())
    }

    @Test
    fun `cancellation closes engine and deletes the unfinished file`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val fake = FakeSpeechEngine().apply { blockSynthesis = CompletableDeferred() }
        val generator = AndroidSpeechAudioGenerator(
            context,
            testDispatchers(ioDispatcher = UnconfinedTestDispatcher(testScheduler)),
            fake.factory(),
        )
        val job = async { generator.generateAll(listOf("Article")) }
        fake.synthesisStarted.await()
        job.cancelAndJoin()

        assertEquals(1, fake.closeCount)
        assertTrue(speechFiles(context).isEmpty())
    }

    @Test
    fun `cancellation after native factory returns closes engine`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val fake = FakeSpeechEngine()
        val generator = AndroidSpeechAudioGenerator(
            context,
            testDispatchers(ioDispatcher = UnconfinedTestDispatcher(testScheduler)),
            fake.factory(),
        )
        val job = async(start = CoroutineStart.LAZY) { generator.generateAll(listOf("Article")) }
        fake.cancelJobOnCreate = job

        job.start()
        job.join()

        assertTrue(job.isCancelled)
        assertEquals(1, fake.closeCount)
        assertTrue(speechFiles(context).isEmpty())
    }

    @Test
    fun `cancellation while the output directory is created leaves none behind`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val generator = AndroidSpeechAudioGenerator(
            context,
            testDispatchers(ioDispatcher = StandardTestDispatcher(testScheduler)),
            FakeSpeechEngine().factory(),
        )
        val before = speechDirectories(context)
        val job = async(start = CoroutineStart.UNDISPATCHED) { generator.createOutputDirectory() }

        job.cancel()
        runCurrent()
        job.join()

        assertTrue(job.isCancelled)
        assertTrue((speechDirectories(context) - before.toSet()).isEmpty())
    }

    @Test
    fun `native wrapper ignores callback from a different utterance`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val native = TextToSpeech(context) { }
        val shadow = Shadow.extract(native) as ShadowTextToSpeech
        val engine = AndroidSpeechSynthesisEngine(native)
        val destination = File(context.cacheDir, "ignored-speech-callback.wav")
        try {
            val synthesis = async { engine.synthesize("First segment", destination) }
            runCurrent()
            val listener = checkNotNull(shadow.utteranceProgressListener)

            listener.onDone("a-different-request")
            runCurrent()

            assertFalse(synthesis.isCompleted)
            synthesis.cancelAndJoin()
        } finally {
            engine.close()
            destination.delete()
        }
    }

    @Test
    fun `oversized segment fails before later segments are synthesized`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val fake = FakeSpeechEngine().apply { oversizedOutput = true }
        val generator = AndroidSpeechAudioGenerator(
            context,
            testDispatchers(ioDispatcher = UnconfinedTestDispatcher(testScheduler)),
            fake.factory(),
        )

        expectFailure<IllegalStateException> { generator.generateAll(listOf("First", "Second")) }

        assertEquals(listOf("First"), fake.segments)
        assertTrue(speechFiles(context).isEmpty())
    }

    @Test
    fun `first segment is emitted while the second is still being synthesised`() = runTest {
        val fake = FakeSpeechEngine().apply { blockedTexts["Second"] = CompletableDeferred() }
        val generator = segmentGenerator(fake)
        val directory = generator.createOutputDirectory()
        val emitted = mutableListOf<SpeechAudioSegment>()

        val job = async { generator.generateSegments(speechRequest(directory, "First", "Second")) { emitted += it } }
        runCurrent()

        assertEquals(listOf(0), emitted.map { it.index })
        assertEquals(1_000L, emitted.single().durationMs)
        assertTrue(emitted.single().file.isFile)
        fake.blockedTexts.getValue("Second").complete(Unit)
        job.await()
        assertEquals(listOf(0, 1), emitted.map { it.index })
        assertEquals(1, fake.closeCount)
        directory.deleteRecursively()
    }

    @Test
    fun `failure in a later segment keeps finished files and removes the partial one`() = runTest {
        val fake = FakeSpeechEngine().apply { failingTexts += "Second" }
        val generator = segmentGenerator(fake)
        val directory = generator.createOutputDirectory()
        val emitted = mutableListOf<SpeechAudioSegment>()

        expectFailure<IllegalStateException> {
            generator.generateSegments(speechRequest(directory, "First", "Second")) { emitted += it }
        }

        assertEquals(emitted.map { it.file }, directory.listFiles().orEmpty().toList())
        assertEquals(1, emitted.size)
        assertEquals(1, fake.closeCount)
        directory.deleteRecursively()
    }

    @Test
    fun `generation resumes from the requested text`() = runTest {
        val fake = FakeSpeechEngine()
        val generator = segmentGenerator(fake)
        val directory = generator.createOutputDirectory()
        val emitted = mutableListOf<SpeechAudioSegment>()

        generator.generateSegments(speechRequest(directory, "First", "Second").copy(firstIndex = 1)) { emitted += it }

        assertEquals(listOf("Second"), fake.segments)
        assertEquals(listOf(1), emitted.map { it.index })
        directory.deleteRecursively()
    }

    @Test
    fun `retry writes to its own file so the cleanup of a cancelled run cannot delete it`() = runTest {
        val generator = segmentGenerator(FakeSpeechEngine())
        val directory = generator.createOutputDirectory()
        val emitted = mutableListOf<SpeechAudioSegment>()

        repeat(2) { generator.generateSegments(speechRequest(directory, "First")) { emitted += it } }

        assertEquals(2, emitted.map { it.file }.distinct().size)
        directory.deleteRecursively()
    }

    @Test
    fun `text without audio frames is skipped`() = runTest {
        val fake = FakeSpeechEngine().apply { silentTexts += "First" }
        val generator = segmentGenerator(fake)
        val directory = generator.createOutputDirectory()
        val emitted = mutableListOf<SpeechAudioSegment>()

        generator.generateSegments(speechRequest(directory, "First", "Second")) { emitted += it }

        assertEquals(listOf(1), emitted.map { it.index })
        assertEquals(emitted.map { it.file }, directory.listFiles().orEmpty().toList())
        directory.deleteRecursively()
    }

    @Test
    fun `segment that never finishes fails after its timeout instead of looking cancelled`() = runTest {
        val fake = FakeSpeechEngine().apply { blockedTexts["First"] = CompletableDeferred() }
        val generator = segmentGenerator(fake)
        val directory = generator.createOutputDirectory()

        val failure = runCatching { generator.generateSegments(speechRequest(directory, "First")) { } }
            .exceptionOrNull()

        assertTrue("Expected a synthesis failure, got $failure", failure is IllegalStateException)
        assertFalse("A timeout must not look like a cancelled job", failure is CancellationException)
        assertEquals(60_000L, testScheduler.currentTime)
        assertEquals(1, fake.closeCount)
        directory.deleteRecursively()
    }

    private fun TestScope.segmentGenerator(fake: FakeSpeechEngine) = AndroidSpeechAudioGenerator(
        ApplicationProvider.getApplicationContext<Application>(),
        testDispatchers(ioDispatcher = UnconfinedTestDispatcher(testScheduler)),
        fake.factory(),
        SpeechLanguageDetector { null },
    )

    private fun speechRequest(directory: File, vararg texts: String) =
        SpeechGenerationRequest(texts.toList(), languageTag = null, directory = directory)

    @Test
    fun `WAV parser skips odd padded metadata chunks`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val source = File(context.cacheDir, "source-speech-odd-chunk.wav")
        try {
            writePcmWav(source, 16_000, 1, 16, ByteArray(16_000), oddJunkChunk = true)

            assertEquals(500L, WavFile.durationMs(source))
        } finally {
            source.delete()
        }
    }

    private fun writePcmWav(
        file: File,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int,
        data: ByteArray,
        oddJunkChunk: Boolean = false,
    ) {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        file.outputStream().use { stream ->
            stream.write("RIFF".toByteArray(Charsets.US_ASCII))
            stream.write(le32(36 + data.size + if (oddJunkChunk) 10 else 0))
            stream.write("WAVE".toByteArray(Charsets.US_ASCII))
            if (oddJunkChunk) {
                stream.write("JUNK".toByteArray(Charsets.US_ASCII))
                stream.write(le32(1))
                stream.write(99)
                stream.write(0)
            }
            stream.write("fmt ".toByteArray(Charsets.US_ASCII))
            stream.write(le32(16))
            stream.write(le16(1))
            stream.write(le16(channels))
            stream.write(le32(sampleRate))
            stream.write(le32(byteRate))
            stream.write(le16(channels * bitsPerSample / 8))
            stream.write(le16(bitsPerSample))
            stream.write("data".toByteArray(Charsets.US_ASCII))
            stream.write(le32(data.size))
            stream.write(data)
        }
    }

    private fun le16(value: Int) = byteArrayOf(value.toByte(), (value ushr 8).toByte())
    private fun le32(value: Int) = byteArrayOf(
        value.toByte(),
        (value ushr 8).toByte(),
        (value ushr 16).toByte(),
        (value ushr 24).toByte(),
    )
    private suspend fun AndroidSpeechAudioGenerator.generateAll(
        texts: List<String>,
        languageTag: String? = null,
    ): File = createOutputDirectory().also { directory ->
        generateSegments(SpeechGenerationRequest(texts, languageTag, directory)) { }
    }

    private fun speechDirectories(context: Application): List<File> =
        context.cacheDir.listFiles().orEmpty().filter { it.name.startsWith("reader-speech-") }

    private fun speechFiles(context: Application): List<File> =
        speechDirectories(context).flatMap { it.listFiles().orEmpty().toList() }

    private suspend inline fun <reified T : Throwable> expectFailure(crossinline block: suspend () -> Unit) {
        var thrown: Throwable? = null
        try {
            block()
        } catch (failure: Throwable) {
            thrown = failure
        }
        assertTrue("Expected ${T::class.java.simpleName}, got ${thrown?.javaClass?.simpleName}", thrown is T)
    }

    private inner class FakeSpeechEngine {
        val segments = mutableListOf<String>()
        val configuredLanguages = mutableListOf<String>()
        var closeCount = 0
        var createCount = 0
        var failSynthesis = false
        var initializationStatus = android.speech.tts.TextToSpeech.SUCCESS
        var oversizedOutput = false
        var supportsLanguage = true
        var blockSynthesis: CompletableDeferred<Unit>? = null
        val blockedTexts = mutableMapOf<String, CompletableDeferred<Unit>>()
        val failingTexts = mutableSetOf<String>()
        val silentTexts = mutableSetOf<String>()
        var cancelJobOnCreate: Job? = null
        val synthesisStarted = CompletableDeferred<Unit>()

        fun factory() = SpeechSynthesisEngineFactory { _, onInitialized ->
            createCount++
            val engine = object : SpeechSynthesisEngine {
                override fun configureLanguage(languageTag: String): Boolean {
                    configuredLanguages += languageTag
                    return supportsLanguage
                }

                override suspend fun synthesize(text: String, destination: File) {
                    synthesisStarted.complete(Unit)
                    blockSynthesis?.await()
                    blockedTexts[text]?.await()
                    if (text in failingTexts) {
                        destination.writeBytes(byteArrayOf(1))
                        error("fake synthesis failure")
                    }
                    if (failSynthesis) error("fake synthesis failure")
                    segments += text
                    val pcm = if (text in silentTexts) byteArrayOf() else ByteArray(ONE_SECOND_BYTES)
                    writePcmWav(destination, 16_000, 1, 16, pcm)
                    if (oversizedOutput) {
                        RandomAccessFile(destination, "rw").use { it.setLength(256L * 1024 * 1024 + 1) }
                    }
                }

                override fun close() {
                    closeCount++
                }
            }
            onInitialized(initializationStatus)
            cancelJobOnCreate?.cancel()
            engine
        }
    }

    private companion object {
        const val ONE_SECOND_BYTES = 32_000
    }
}

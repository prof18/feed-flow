package com.prof18.feedflow.android.audio

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.prof18.feedflow.core.utils.DispatcherProvider
import com.prof18.feedflow.shared.domain.ReaderContentLanguage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.RandomAccessFile
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val MAX_SEGMENT_LENGTH = 500
private const val MAX_LANGUAGE_SAMPLE_LENGTH = 4_000
private const val MAX_OUTPUT_BYTES = 256L * 1024L * 1024L
private const val TAG = "SpeechAudioGenerator"
private const val MILLIS_PER_SECOND = 1_000L
private val SEGMENT_TIMEOUT = 60.seconds
private const val WAV_RIFF_HEADER_BYTES = 12L
private const val WAV_CHUNK_HEADER_BYTES = 8L
private const val PCM_FORMAT_CHUNK_BYTES = 16
private const val PCM_FORMAT_CODE = 1
private const val RIFF_PAD_FLAG = 1L
private const val UINT8_MASK = 0xffL
private const val UINT8_BITS = 8
private const val UINT32_BYTES = 4

// System TTS writes one file per segment, so playback can start before the whole article is synthesised.
class AndroidSpeechAudioGenerator internal constructor(
    context: Context,
    private val dispatcherProvider: DispatcherProvider,
    private val engineFactory: SpeechSynthesisEngineFactory = AndroidSpeechSynthesisEngineFactory,
    private val languageDetector: SpeechLanguageDetector = AndroidSpeechLanguageDetector(context),
) : SpeechAudioGenerating {
    constructor(context: Context, dispatcherProvider: DispatcherProvider) :
        this(context, dispatcherProvider, AndroidSpeechSynthesisEngineFactory)

    private val appContext = context.applicationContext
    private val cachePreparationMutex = Mutex()
    private var cachePrepared = false

    override suspend fun generateSegments(
        request: SpeechGenerationRequest,
        onSegment: suspend (SpeechAudioSegment) -> Unit,
    ) {
        requireValidTexts(request.texts)
        val started = TimeSource.Monotonic.markNow()
        val engine = createConfiguredEngine(request.texts, request.languageTag)
        try {
            var totalBytes = withContext(dispatcherProvider.io) {
                request.directory.listFiles().orEmpty().sumOf { it.length() }
            }
            var emitted = 0
            for (index in request.firstIndex..request.texts.lastIndex) {
                val segment = synthesizeSegment(engine, request, index, totalBytes) ?: continue
                totalBytes += withContext(dispatcherProvider.io) { segment.file.length() }
                if (emitted == 0) {
                    Log.i(TAG, "First speech segment ready: elapsedMs=${started.elapsedNow().inWholeMilliseconds}")
                }
                emitted++
                onSegment(segment)
            }
            Log.i(
                TAG,
                "Generated speech audio: elapsedMs=${started.elapsedNow().inWholeMilliseconds} " +
                    "bytes=$totalBytes segments=$emitted",
            )
        } finally {
            withContext(NonCancellable + dispatcherProvider.main) { runCatching { engine.close() } }
        }
    }

    /** Returns null when the engine produced no audio for the text. */
    private suspend fun synthesizeSegment(
        engine: SpeechSynthesisEngine,
        request: SpeechGenerationRequest,
        index: Int,
        existingBytes: Long,
    ): SpeechAudioSegment? {
        // A cancelled run still deletes its unfinished file, so Retry must not write to the same one.
        val file = File(request.directory, "segment-$index-${UUID.randomUUID()}.wav")
        var segment: SpeechAudioSegment? = null
        try {
            withSpeechTimeout(SEGMENT_TIMEOUT) { engine.synthesize(request.texts[index], file) }
            val durationMs = withContext(dispatcherProvider.io) {
                check(existingBytes + file.length() <= MAX_OUTPUT_BYTES) { "Speech audio exceeds the 256 MiB limit" }
                WavFile.durationMs(file)
            }
            segment = durationMs?.let { SpeechAudioSegment(index, file, it) }
            return segment
        } finally {
            if (segment == null) {
                withContext(NonCancellable + dispatcherProvider.io) { file.delete() }
            }
        }
    }

    private fun requireValidTexts(texts: List<String>) {
        require(texts.isNotEmpty()) { "At least one speech segment is required" }
        require(texts.all { it.isNotBlank() && it.length <= MAX_SEGMENT_LENGTH }) {
            "Speech segments must be non-empty and at most $MAX_SEGMENT_LENGTH UTF-16 units"
        }
    }

    // A timeout is a synthesis failure. As a CancellationException the caller would mistake it for a cancelled job.
    private suspend fun <T> withSpeechTimeout(timeout: Duration, block: suspend () -> T): T =
        try {
            withTimeout(timeout) { block() }
        } catch (expired: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            throw IllegalStateException("Speech synthesis timed out", expired)
        }

    override suspend fun createOutputDirectory(): File {
        var createdDirectory: File? = null
        try {
            val directory = cachePreparationMutex.withLock {
                withContext(NonCancellable + dispatcherProvider.io) {
                    if (!cachePrepared) {
                        val children = checkNotNull(appContext.cacheDir.listFiles()) {
                            "Could not list the application cache directory"
                        }
                        children.filter { it.name.startsWith(SPEECH_DIRECTORY_PREFIX) }.forEach { orphan ->
                            check(orphan.deleteRecursively() || !orphan.exists()) {
                                "Could not remove orphaned speech audio"
                            }
                        }
                        cachePrepared = true
                    }
                    File(appContext.cacheDir, "$SPEECH_DIRECTORY_PREFIX${UUID.randomUUID()}")
                        .also { directory ->
                            check(directory.mkdirs()) { "Could not create temporary speech directory" }
                            createdDirectory = directory
                        }
                }
            }
            currentCoroutineContext().ensureActive()
            return directory
        } catch (failure: Throwable) {
            withContext(NonCancellable + dispatcherProvider.io) { createdDirectory?.deleteRecursively() }
            throw failure
        }
    }

    private suspend fun createConfiguredEngine(texts: List<String>, languageTag: String?): SpeechSynthesisEngine {
        val engine = createEngineAndAwaitInit()
        try {
            val selectedLanguageTag = ReaderContentLanguage.normalize(languageTag)
                ?: withContext(dispatcherProvider.default) {
                    ReaderContentLanguage.normalize(languageDetector.detectLanguage(languageSample(texts)))
                }
            if (selectedLanguageTag != null) {
                val languageConfigured = withContext(dispatcherProvider.main) {
                    engine.configureLanguage(selectedLanguageTag)
                }
                check(languageConfigured) { "Speech engine does not support language: $selectedLanguageTag" }
            }
            return engine
        } catch (failure: Throwable) {
            withContext(NonCancellable + dispatcherProvider.main) { runCatching { engine.close() } }
            throw failure
        }
    }

    private suspend fun createEngineAndAwaitInit(): SpeechSynthesisEngine {
        val initialized = CompletableDeferred<Int>()
        var created: SpeechSynthesisEngine? = null
        try {
            withContext(dispatcherProvider.main) {
                // The callback may arrive synchronously, before create() returns its engine.
                created = engineFactory.create(appContext) { status ->
                    if (!initialized.isCompleted) initialized.complete(status)
                }
            }
            val engine = checkNotNull(created) { "Speech engine factory returned no engine" }
            val status = withSpeechTimeout(15.seconds) { initialized.await() }
            check(status == TextToSpeech.SUCCESS) { "Speech engine initialization failed: $status" }
            return engine
        } catch (failure: Throwable) {
            withContext(NonCancellable + dispatcherProvider.main) { runCatching { created?.close() } }
            throw failure
        }
    }

    private fun languageSample(segments: List<String>): String = buildString {
        for (segment in segments) {
            if (isNotEmpty() && length < MAX_LANGUAGE_SAMPLE_LENGTH) append(' ')
            val remaining = MAX_LANGUAGE_SAMPLE_LENGTH - length
            append(segment, 0, minOf(segment.length, remaining))
            if (length >= MAX_LANGUAGE_SAMPLE_LENGTH) break
        }
    }
}

private const val SPEECH_DIRECTORY_PREFIX = "reader-speech-"

internal fun interface SpeechSynthesisEngineFactory {
    fun create(context: Context, onInitialized: (Int) -> Unit): SpeechSynthesisEngine
}

internal interface SpeechSynthesisEngine {
    fun configureLanguage(languageTag: String): Boolean
    suspend fun synthesize(text: String, destination: File)
    fun close()
}

private object AndroidSpeechSynthesisEngineFactory : SpeechSynthesisEngineFactory {
    override fun create(context: Context, onInitialized: (Int) -> Unit): SpeechSynthesisEngine {
        val native = TextToSpeech(context) { status -> onInitialized(status) }
        return AndroidSpeechSynthesisEngine(native)
    }
}

internal class AndroidSpeechSynthesisEngine(
    private val tts: TextToSpeech,
) : SpeechSynthesisEngine {
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun configureLanguage(languageTag: String): Boolean {
        val requestedLocale = Locale.forLanguageTag(languageTag)
        val result = tts.setLanguage(requestedLocale)
        val selectedLocale = tts.voice?.locale
        return result >= 0 && selectedLocale?.language == requestedLocale.language
    }

    override suspend fun synthesize(text: String, destination: File) {
        withContext(Dispatchers.Main.immediate) {
            suspendCancellableCoroutine { continuation ->
                val requestID = UUID.randomUUID().toString()
                val resumed = AtomicBoolean(false)
                val listener = object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit

                    override fun onDone(callbackID: String?) {
                        if (callbackID == requestID && resumed.compareAndSet(false, true)) {
                            continuation.resume(Unit)
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(callbackID: String?) {
                        if (callbackID == requestID) fail(IllegalStateException("Speech synthesis failed"))
                    }

                    override fun onError(callbackID: String?, errorCode: Int) {
                        if (callbackID == requestID) {
                            fail(IllegalStateException("Speech synthesis failed: $errorCode"))
                        }
                    }

                    private fun fail(error: Throwable) {
                        if (resumed.compareAndSet(false, true)) continuation.resumeWithException(error)
                    }
                }
                tts.setOnUtteranceProgressListener(listener)
                continuation.invokeOnCancellation {
                    mainHandler.post { tts.stop() }
                }
                val result = tts.synthesizeToFile(text, Bundle(), destination, requestID)
                if (result != TextToSpeech.SUCCESS && resumed.compareAndSet(false, true)) {
                    continuation.resumeWithException(IllegalStateException("Speech enqueue failed: $result"))
                }
            }
        }
    }

    override fun close() {
        tts.stop()
        tts.shutdown()
    }
}

internal object WavFile {
    private data class Format(val code: Int, val byteRate: Long, val blockAlign: Int)

    private data class WavInfo(val format: Format, val dataLength: Long)

    /** Returns null when the file holds no audio frames. */
    fun durationMs(file: File): Long? {
        val info = inspect(file)
        check(info.format.code == PCM_FORMAT_CODE) { "Only uncompressed PCM speech WAV is supported" }
        check(info.format.byteRate > 0L) { "Invalid PCM byte rate" }
        check(info.format.blockAlign > 0 && info.dataLength % info.format.blockAlign == 0L) {
            "Incomplete PCM sample frame"
        }
        if (info.dataLength == 0L) return null
        return info.dataLength * MILLIS_PER_SECOND / info.format.byteRate
    }

    private fun inspect(file: File): WavInfo {
        RandomAccessFile(file, "r").use { source ->
            require(
                source.length() >= WAV_RIFF_HEADER_BYTES && readAscii(source, length = 4) == "RIFF",
            ) { "Invalid RIFF WAV" }
            val riffSize = readU32(source)
            require(readAscii(source, length = 4) == "WAVE") { "Invalid WAVE header" }
            val riffEnd = WAV_CHUNK_HEADER_BYTES + riffSize
            require(riffEnd <= source.length() && riffEnd >= WAV_RIFF_HEADER_BYTES) { "Truncated WAV" }
            var format: Format? = null
            var dataLength: Long? = null
            while (source.filePointer + WAV_CHUNK_HEADER_BYTES <= riffEnd) {
                val chunkId = readAscii(source, length = 4)
                val chunkLength = readU32(source)
                val chunkStart = source.filePointer
                val nextChunk = Math.addExact(chunkStart, chunkLength + (chunkLength and RIFF_PAD_FLAG))
                require(nextChunk <= riffEnd && nextChunk <= source.length()) { "Truncated WAV chunk" }
                when (chunkId) {
                    "fmt " -> {
                        require(chunkLength == PCM_FORMAT_CHUNK_BYTES.toLong()) { "Unsupported WAV format chunk" }
                        val bytes = ByteArray(PCM_FORMAT_CHUNK_BYTES)
                        source.readFully(bytes)
                        val parsed = Format(
                            code = u16(bytes, offset = 0),
                            byteRate = u32(bytes, offset = 8),
                            blockAlign = u16(bytes, offset = 12),
                        )
                        require(format == null) { "Duplicate WAV format chunk" }
                        format = parsed
                    }
                    "data" -> {
                        require(dataLength == null) { "Multiple WAV data chunks are unsupported" }
                        dataLength = chunkLength
                    }
                }
                source.seek(nextChunk)
            }
            return WavInfo(
                format = checkNotNull(format) { "WAV format chunk missing" },
                dataLength = checkNotNull(dataLength) { "WAV data chunk missing" },
            )
        }
    }

    private fun readAscii(file: RandomAccessFile, length: Int): String =
        ByteArray(length).also(file::readFully).toString(Charsets.US_ASCII)

    private fun readU32(file: RandomAccessFile): Long =
        ByteArray(UINT32_BYTES).also(file::readFully).decodeU32(0)

    private fun u16(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and UINT8_MASK.toInt()) or
            ((bytes[offset + 1].toInt() and UINT8_MASK.toInt()) shl UINT8_BITS)

    private fun u32(bytes: ByteArray, offset: Int): Long = bytes.decodeU32(offset)

    private fun ByteArray.decodeU32(offset: Int): Long {
        var value = 0L
        repeat(UINT32_BYTES) { byteIndex ->
            value = value or ((this[offset + byteIndex].toLong() and UINT8_MASK) shl (byteIndex * UINT8_BITS))
        }
        return value
    }
}

package com.prof18.feedflow.android.audio

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

/**
 * Speech generator that tests drive by hand through [generations]. With [automatic], every request emits one
 * segment per remaining text and completes at once.
 */
internal class TestSpeechGenerator(
    private val automatic: Boolean = false,
    private val ignoresCancellation: Boolean = false,
    private val writeAudio: (File, Long) -> Unit = { file, _ -> file.writeBytes(byteArrayOf(1, 2, 3)) },
) : SpeechAudioGenerating {
    val generations = mutableListOf<TestSpeechGeneration>()
    val directories = mutableListOf<File>()
    val requests get() = generations.map { it.request }

    override suspend fun createOutputDirectory(): File {
        val cache = ApplicationProvider.getApplicationContext<Application>().cacheDir
        return File(cache, "reader-speech-${UUID.randomUUID()}").also {
            check(it.mkdirs())
            directories += it
        }
    }

    override suspend fun generateSegments(
        request: SpeechGenerationRequest,
        onSegment: suspend (SpeechAudioSegment) -> Unit,
    ) {
        val generation = TestSpeechGeneration(request, writeAudio)
        generations += generation
        if (automatic) {
            repeat(request.texts.size - request.firstIndex) { generation.emit() }
            generation.complete()
        }
        if (ignoresCancellation) {
            withContext(NonCancellable) { generation.run(onSegment) }
        } else {
            generation.run(onSegment)
        }
    }
}

internal class TestSpeechGeneration(
    val request: SpeechGenerationRequest,
    private val writeAudio: (File, Long) -> Unit,
) {
    private val steps = Channel<suspend (suspend (SpeechAudioSegment) -> Unit) -> Boolean>(Channel.UNLIMITED)
    private var nextIndex = request.firstIndex

    fun emit(durationMs: Long = 90_000) {
        val index = nextIndex++
        steps.trySend { onSegment ->
            val file = File(request.directory, "segment-$index.wav")
            if (request.directory.isDirectory) writeAudio(file, durationMs)
            onSegment(SpeechAudioSegment(index, file, durationMs))
            true
        }
    }

    fun complete() {
        steps.trySend { false }
    }

    fun fail() {
        steps.trySend { error("generator failed") }
    }

    suspend fun run(onSegment: suspend (SpeechAudioSegment) -> Unit) {
        for (step in steps) {
            if (!step(onSegment)) return
        }
    }
}

/** Writes a silent PCM WAV that a real player can play. */
internal fun writeSilence(file: File, durationMs: Long) {
    val bytes = (durationMs * BYTES_PER_MS).toInt()
    val wav = ByteBuffer.allocate(WAV_HEADER_BYTES + bytes).order(ByteOrder.LITTLE_ENDIAN)
    wav.put("RIFF".toByteArray()).putInt(WAV_HEADER_BYTES - 8 + bytes).put("WAVEfmt ".toByteArray())
        .putInt(16).putShort(1).putShort(1).putInt(8_000).putInt(16_000).putShort(2).putShort(16)
        .put("data".toByteArray()).putInt(bytes)
    file.writeBytes(wav.array())
}

private const val BYTES_PER_MS = 16
private const val WAV_HEADER_BYTES = 44

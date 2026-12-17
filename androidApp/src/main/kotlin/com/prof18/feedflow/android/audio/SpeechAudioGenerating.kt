package com.prof18.feedflow.android.audio

import java.io.File

interface SpeechAudioGenerating {
    suspend fun createOutputDirectory(): File

    /** Synthesises [SpeechGenerationRequest.texts] in order. The caller owns the directory and every emitted file. */
    suspend fun generateSegments(
        request: SpeechGenerationRequest,
        onSegment: suspend (SpeechAudioSegment) -> Unit,
    )
}

data class SpeechGenerationRequest(
    val texts: List<String>,
    val languageTag: String?,
    val directory: File,
    val firstIndex: Int = 0,
)

data class SpeechAudioSegment(val index: Int, val file: File, val durationMs: Long)

package com.prof18.feedflow.android.audio

import java.io.File

/** The speech audio of one article. It grows by one segment at a time while the article is synthesised. */
internal data class SpeechTrack(
    val playbackId: String,
    val directory: File,
    val texts: List<String>,
    val segments: List<SpeechAudioSegment> = emptyList(),
    val isComplete: Boolean = false,
) {
    val durationMs: Long = segments.sumOf { it.durationMs }

    /** The first text that still needs audio. */
    val nextIndex: Int = (segments.lastOrNull()?.index ?: -1) + 1

    /** How much of the text has audio, from 0 to 1. */
    val preparedFraction: Float
        get() = texts.take(nextIndex).sumOf { it.length }.toFloat() / texts.sumOf { it.length }.coerceAtLeast(1)

    fun hasAllFiles(): Boolean = directory.isDirectory && segments.all { it.file.isFile }

    fun startOf(item: Int): Long = segments.take(item).sumOf { it.durationMs }

    /** Returns the playlist item and the position inside it. The track must have a segment. */
    fun locate(positionMs: Long): Pair<Int, Long> {
        var start = 0L
        segments.forEachIndexed { item, segment ->
            if (positionMs < start + segment.durationMs) return item to positionMs - start
            start += segment.durationMs
        }
        return segments.lastIndex to segments.last().durationMs
    }
}

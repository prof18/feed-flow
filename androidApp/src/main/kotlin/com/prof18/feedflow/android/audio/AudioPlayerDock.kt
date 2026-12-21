package com.prof18.feedflow.android.audio

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings
import com.prof18.feedflow.android.ui.utils.exposeTestTagsAsResourceIds
import java.util.Locale

@Composable
internal fun AudioPlayerDock(
    state: AudioPlaybackState,
    onToggle: () -> Unit,
    onClose: () -> Unit,
    onSeek: (Long) -> Unit,
    onPlaybackSpeedChange: (AudioPlaybackSpeed) -> Unit,
    onOpenEpisode: ((AudioEpisode) -> Unit)?,
    onOpenExternal: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val episode = state.episode ?: return
    val strings = LocalFeedFlowStrings.current
    var seekPosition by remember(episode.playbackId) { mutableStateOf<Float?>(null) }
    Column(modifier = modifier.testTag("audio_player")) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(48.dp).clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            ) {
                Icon(Icons.Default.Headphones, null, tint = MaterialTheme.colorScheme.primary)
                episode.artworkUrl?.let { artwork ->
                    AsyncImage(
                        model = artwork,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(48.dp),
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f).then(
                    if (onOpenEpisode != null) {
                        Modifier.testTag("audio_dock_return_to_episode")
                            .clickable(onClickLabel = strings.audioReturnToEpisode) { onOpenEpisode(episode) }
                    } else {
                        Modifier
                    },
                ).padding(horizontal = 12.dp),
            ) {
                EpisodeLabels(episode, state)
            }
            if (state.isPreparingSpeech) {
                SpeechPreparationIndicator(modifier = Modifier.testTag("audio_preparing"))
            } else {
                PlaybackToggle(isPlaying = state.isPlaying, isLoading = state.isLoading, onToggle = onToggle)
            }
            IconButton(onClick = onClose, modifier = Modifier.testTag("audio_close_player")) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = if (state.isPreparingSpeech) {
                        strings.cancelButton
                    } else {
                        strings.audioClosePlayer
                    },
                )
            }
        }
        if (state.failed) {
            AudioFailureRow(episode, onToggle, onOpenExternal)
        }
        // Only the bar of the same episode fades into its seek bar.
        key(episode.playbackId) {
            Crossfade(targetState = state.hasKnownDuration, label = "audio_progress") { hasKnownDuration ->
                if (hasKnownDuration) {
                    val position = seekPosition ?: state.positionMs.toFloat()
                    Slider(
                        value = position,
                        onValueChange = { seekPosition = it },
                        onValueChangeFinished = {
                            seekPosition?.let { onSeek(it.toLong()) }
                            seekPosition = null
                        },
                        valueRange = 0f..state.durationMs.coerceAtLeast(1).toFloat(),
                        enabled = state.canSeek,
                        modifier = Modifier.padding(horizontal = 16.dp).testTag("audio_seek")
                            .semantics {
                                contentDescription = strings.audioSeek
                                stateDescription = spokenAudioTime(position.toLong())
                            },
                    )
                } else {
                    SpeechPreparedBar(state.preparedFraction, isGenerating = state.isGeneratingSpeech)
                }
            }
        }
        PlaybackTimeRow(state, episode.kind, onPlaybackSpeedChange)
        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
    }
}

@Composable
private fun ColumnScope.EpisodeLabels(episode: AudioEpisode, state: AudioPlaybackState) {
    val strings = LocalFeedFlowStrings.current
    Text(
        text = episode.title,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.testTag("audio_player_title"),
    )
    val isSpeech = episode.kind == AudioSourceKind.SPEECH
    // Speech often loads between segments, so its status takes the feed's line and the dock keeps its size.
    val subtitle = when {
        isSpeech && state.isPreparingSpeech -> strings.readerModeTtsPreparing
        isSpeech && state.isLoading -> strings.audioLoading
        else -> episode.feedName
    }
    subtitle?.let {
        Text(
            text = it,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (!isSpeech && state.isLoading) {
        Text(strings.audioLoading, style = MaterialTheme.typography.labelSmall)
    }
}

/** Holds the place of the seek bar and fills up, like buffering, until the whole article has audio. */
@Composable
private fun SpeechPreparedBar(preparedFraction: Float, isGenerating: Boolean) {
    val description = LocalFeedFlowStrings.current.readerModeTtsPreparing
    val fraction by animateFloatAsState(preparedFraction, label = "audio_prepared")
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(48.dp),
    ) {
        LinearProgressIndicator(
            progress = { fraction },
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
            trackColor = MaterialTheme.colorScheme.secondaryContainer,
            gapSize = 0.dp,
            drawStopIndicator = {},
            modifier = Modifier.fillMaxWidth().height(16.dp).clip(MaterialTheme.shapes.small)
                .testTag("audio_prepared").semantics { if (isGenerating) contentDescription = description },
        )
    }
}

@Composable
private fun PlaybackTimeRow(
    state: AudioPlaybackState,
    kind: AudioSourceKind,
    onPlaybackSpeedChange: (AudioPlaybackSpeed) -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Equal sides keep the speed in the middle whatever stands next to it.
        val timeModifier = if (kind == AudioSourceKind.SPEECH) Modifier.weight(1f) else Modifier
        Box(modifier = timeModifier) {
            if (!state.isPreparingSpeech) {
                Text(
                    audioTime(state.positionMs),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.testTag("audio_position"),
                )
            }
        }
        PlaybackSpeedSelector(state.playbackSpeed, onPlaybackSpeedChange)
        Box(modifier = timeModifier, contentAlignment = Alignment.CenterEnd) {
            if (state.hasKnownDuration) {
                Text(
                    audioTime(state.durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.testTag("audio_duration"),
                )
            } else if (state.isGeneratingSpeech && !state.isPreparingSpeech) {
                Text(
                    LocalFeedFlowStrings.current.readerModeTtsPreparingRest,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

/** The length of an article is unknown until all of its audio exists. */
private val AudioPlaybackState.hasKnownDuration: Boolean
    get() = episode?.kind != AudioSourceKind.SPEECH || (!isGeneratingSpeech && !isPreparingSpeech && durationMs > 0)

/** Takes the place of the play button while there is nothing to play or pause. */
@Composable
internal fun SpeechPreparationIndicator(modifier: Modifier = Modifier) {
    Box(contentAlignment = Alignment.Center, modifier = modifier.size(48.dp)) {
        LoadingSpinner()
    }
}

@Composable
private fun LoadingSpinner() {
    CircularProgressIndicator(
        modifier = Modifier.size(24.dp),
        strokeWidth = 2.dp,
    )
}

@Composable
private fun PlaybackToggle(isPlaying: Boolean, isLoading: Boolean, onToggle: () -> Unit) {
    val strings = LocalFeedFlowStrings.current
    val label = if (isPlaying) strings.audioPause else strings.audioPlay
    IconButton(
        onClick = onToggle,
        modifier = Modifier
            .testTag(if (isPlaying) "audio_pause" else "audio_play")
            .semantics { contentDescription = label },
    ) {
        if (isLoading) {
            LoadingSpinner()
        } else {
            Icon(
                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = label,
            )
        }
    }
}

@Composable
private fun AudioFailureRow(
    episode: AudioEpisode,
    onRetry: () -> Unit,
    onOpenExternal: (String) -> Unit,
) {
    val strings = LocalFeedFlowStrings.current
    val isSpeech = episode.kind == AudioSourceKind.SPEECH
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = if (isSpeech) strings.readerModeTtsError else strings.audioPlaybackFailed,
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f),
        )
        if (isSpeech) {
            TextButton(onClick = onRetry) { Text(strings.retryButton) }
        } else {
            TextButton(onClick = { onOpenExternal(episode.url) }) { Text(strings.audioOpenExternal) }
        }
    }
}

@Composable
private fun PlaybackSpeedSelector(speed: AudioPlaybackSpeed, onSpeedChange: (AudioPlaybackSpeed) -> Unit) {
    val strings = LocalFeedFlowStrings.current
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(
            onClick = { expanded = true },
            modifier = Modifier.testTag("audio_speed").semantics { contentDescription = strings.audioPlaybackSpeed },
        ) {
            Text(speed.formattedLabel())
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.exposeTestTagsAsResourceIds(),
        ) {
            AudioPlaybackSpeed.entries.forEach { option ->
                val isSelected = option == speed
                DropdownMenuItem(
                    text = { Text(option.formattedLabel()) },
                    trailingIcon = if (isSelected) {
                        { Icon(Icons.Default.Check, contentDescription = null) }
                    } else {
                        null
                    },
                    onClick = {
                        onSpeedChange(option)
                        expanded = false
                    },
                    modifier = Modifier.testTag("audio_speed_${option.labelValue}")
                        .semantics { selected = isSelected },
                )
            }
        }
    }
}

private fun audioTime(milliseconds: Long): String {
    val (hours, minutes, seconds) = timeParts(milliseconds)
    val paddedSeconds = seconds.toString().padStart(2, '0')
    return if (hours > 0) {
        "$hours:${minutes.toString().padStart(2, '0')}:$paddedSeconds"
    } else {
        "$minutes:$paddedSeconds"
    }
}

/** TalkBack can read "1:15" as a time of day, so the units are spelled out. */
private fun spokenAudioTime(milliseconds: Long): String {
    val (hours, minutes, seconds) = timeParts(milliseconds)
    val format = MeasureFormat.getInstance(Locale.getDefault(), MeasureFormat.FormatWidth.WIDE)
    val hoursMeasure = Measure(hours, MeasureUnit.HOUR)
    val minutesMeasure = Measure(minutes, MeasureUnit.MINUTE)
    val secondsMeasure = Measure(seconds, MeasureUnit.SECOND)
    return when {
        hours > 0 -> format.formatMeasures(hoursMeasure, minutesMeasure, secondsMeasure)
        minutes > 0 -> format.formatMeasures(minutesMeasure, secondsMeasure)
        else -> format.formatMeasures(secondsMeasure)
    }
}

private fun timeParts(milliseconds: Long): Triple<Long, Long, Long> {
    val seconds = milliseconds.coerceAtLeast(0) / MILLIS_PER_SECOND
    val minutes = seconds / SECONDS_PER_MINUTE
    return Triple(minutes / MINUTES_PER_HOUR, minutes % MINUTES_PER_HOUR, seconds % SECONDS_PER_MINUTE)
}

private const val MILLIS_PER_SECOND = 1000
private const val SECONDS_PER_MINUTE = 60
private const val MINUTES_PER_HOUR = 60

internal fun readerAudioDockContent(
    state: AudioPlaybackState,
    player: AndroidAudioPlayer,
    onOpenExternal: (String) -> Unit,
    onOpenEpisode: ((AudioEpisode) -> Unit)? = null,
): (@Composable () -> Unit)? {
    if (state.episode == null) return null
    return {
        AudioPlayerDock(
            state = state,
            onToggle = player::togglePlayback,
            onClose = player::close,
            onSeek = player::seek,
            onPlaybackSpeedChange = player::setPlaybackSpeed,
            onOpenEpisode = onOpenEpisode,
            onOpenExternal = onOpenExternal,
        )
    }
}

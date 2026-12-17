package com.prof18.feedflow.android.audio

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import com.prof18.feedflow.android.AudioUrlOpener
import com.prof18.feedflow.core.model.AudioEnclosure
import com.prof18.feedflow.core.model.ReaderModeData
import com.prof18.feedflow.shared.domain.audio.AudioPlaybackPositionRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.util.Locale

class AndroidAudioPlayer(
    private val context: Context,
    private val positions: AudioPlaybackPositionRepository,
    private val speechGenerator: SpeechAudioGenerating,
    private val speechText: suspend (String?, String) -> List<String> = { _, _ -> error("Speech text not configured") },
) {
    private val mutableState = MutableStateFlow(AudioPlaybackState())
    val state = mutableState.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var ticker: Job? = null
    private var player: Player? = null
    private var pendingEpisode: AudioEpisode? = null
    private var completed = false
    private var hasValidPosition = false
    private var selectedSpeed = AudioPlaybackSpeed.NORMAL
    private var speechJob: Job? = null
    private var speechGeneration = 0L
    private var speechRequest: SpeechRequest? = null
    private val mutableSpeechTrack = MutableStateFlow<SpeechTrack?>(null)
    internal val speechTrack: StateFlow<SpeechTrack?> = mutableSpeechTrack.asStateFlow()

    /** Where speech starts once the track reaches it. Every failure sets it to the point Retry continues from. */
    private var speechStartMs = 0L

    private var listener: Player.Listener? = null

    private fun playerListener(sourcePlayer: Player): Player.Listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (player !== this@AndroidAudioPlayer.player || pendingEpisode != null) return
            if (player.currentMediaItem?.mediaId != state.value.episode?.playbackId) return
            if (state.value.isPreparingSpeech) {
                // A retry waits for audio with the old playlist loaded, so the notification can still pause it.
                if (events.contains(Player.EVENT_PLAY_WHEN_READY_CHANGED)) {
                    mutableState.value = state.value.copy(isPlaying = player.playWhenReady)
                }
                return
            }
            if (player.playbackState == Player.STATE_READY) hasValidPosition = true
            if (player.playbackState == Player.STATE_ENDED && !playNextSegment(player)) onAudioEnded(player)
            publishState()
            if (events.contains(Player.EVENT_PLAY_WHEN_READY_CHANGED) ||
                events.contains(Player.EVENT_POSITION_DISCONTINUITY)
            ) {
                savePosition()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            if (sourcePlayer !== player || state.value.isPreparingSpeech ||
                sourcePlayer.currentMediaItem?.mediaId != state.value.episode?.playbackId
            ) {
                return
            }
            savePosition()
            if (hasValidPosition) currentTrack()?.let { speechStartMs = articlePosition(sourcePlayer, it) }
            cancelSpeechPreparation()
            showFailure()
            player?.pause()
        }
    }

    fun playReaderEpisode(article: ReaderModeData, untitledTitle: String) {
        AudioEnclosure.validatedUrl(article.audioUrl)?.let { audioUrl ->
            playEpisode(
                AudioEpisode(
                    itemId = article.id.id,
                    url = audioUrl,
                    title = article.title?.takeIf { it.isNotBlank() } ?: untitledTitle,
                    feedName = article.siteName,
                    artworkUrl = article.audioImageUrl,
                ),
            )
        }
    }

    fun isSpeechFor(article: ReaderModeData): Boolean {
        val request = speechRequest ?: return false
        return state.value.episode?.kind == AudioSourceKind.SPEECH &&
            request.article.id == article.id && request.article.title == article.title &&
            request.article.content == article.content && request.article.languageTag == article.languageTag
    }

    fun playReaderSpeech(article: ReaderModeData, untitledTitle: String) {
        val title = article.title?.takeIf { it.isNotBlank() } ?: untitledTitle
        val source = if (article.title == null) {
            byteArrayOf((-1).toByte()) + "\u0000${article.content}".toByteArray(Charsets.UTF_8)
        } else {
            "${article.title}\u0000${article.content}".toByteArray(Charsets.UTF_8)
        }
        val languageSource = "speech-language-v1\u0000".toByteArray(Charsets.UTF_8) + source +
            "\u0000${article.languageTag.orEmpty()}".toByteArray(Charsets.UTF_8)
        val key = MessageDigest.getInstance("SHA-256")
            .digest(languageSource)
            .joinToString("") { "%02x".format(Locale.ROOT, it) }
        val request = SpeechRequest(article, title, key)
        if (state.value.episode?.playbackId == request.episode.playbackId) {
            if (state.value.isPreparingSpeech) close() else togglePlayback()
            return
        }
        speechRequest = request
        val track = speechTrack.value
        if (track?.playbackId == request.episode.playbackId && track.isComplete && track.hasAllFiles()) {
            playCachedSpeech(request, track)
        } else {
            prepareSpeech(request)
        }
    }

    private fun playCachedSpeech(request: SpeechRequest, track: SpeechTrack) {
        savePosition()
        completed = false
        hasValidPosition = false
        speechStartMs = positions.getPosition(track.playbackId).takeIf { it < track.durationMs } ?: 0
        mutableState.value = AudioPlaybackState(
            episode = request.episode,
            isPlaying = true,
            positionMs = speechStartMs,
            durationMs = track.durationMs,
            playbackSpeed = selectedSpeed,
        )
        startSpeech()
    }

    private fun prepareSpeech(request: SpeechRequest) {
        savePosition()
        player?.pause()
        player?.clearMediaItems()
        deleteSpeechTrack()
        pendingEpisode = null
        completed = false
        hasValidPosition = false
        speechStartMs = positions.getPosition(request.episode.playbackId)
        mutableState.value = AudioPlaybackState(
            episode = request.episode,
            isPlaying = true,
            isLoading = true,
            isPreparingSpeech = true,
            isGeneratingSpeech = true,
            playbackSpeed = selectedSpeed,
        )
        generateSpeech(request)
    }

    private fun retrySpeech(request: SpeechRequest) {
        val track = speechTrack.value
        if (track == null || track.playbackId != request.episode.playbackId || !track.hasAllFiles()) {
            prepareSpeech(request)
            return
        }
        if (track.isComplete && track.durationMs <= speechStartMs) speechStartMs = 0
        completed = false
        hasValidPosition = false
        val canStart = track.durationMs > speechStartMs
        mutableState.value = state.value.copy(
            isPlaying = true,
            isLoading = true,
            isPreparingSpeech = !canStart,
            isGeneratingSpeech = !track.isComplete,
            canSeek = false,
            failed = false,
        )
        if (canStart) startSpeech() else player?.play()
        if (!track.isComplete && !state.value.failed) generateSpeech(request)
    }

    /** Synthesises every text the track still misses, creating the track first when there is none. */
    private fun generateSpeech(request: SpeechRequest) {
        cancelSpeechPreparation()
        val generation = speechGeneration
        speechJob = scope.launch {
            try {
                val track = speechTrack.value ?: createSpeechTrack(request, generation) ?: return@launch
                speechGenerator.generateSegments(
                    SpeechGenerationRequest(
                        texts = track.texts,
                        languageTag = request.article.languageTag,
                        directory = track.directory,
                        firstIndex = track.nextIndex,
                    ),
                ) { segment ->
                    if (generation == speechGeneration) onSpeechSegment(segment)
                }
                if (generation == speechGeneration) onSpeechGenerated()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (generation == speechGeneration) onSpeechGenerationFailed()
            } finally {
                if (generation == speechGeneration) speechJob = null
            }
        }
    }

    private suspend fun createSpeechTrack(request: SpeechRequest, generation: Long): SpeechTrack? {
        val texts = speechText(request.article.title, request.article.content)
        val directory = speechGenerator.createOutputDirectory()
        if (generation != speechGeneration) {
            directory.deleteRecursively()
            return null
        }
        return SpeechTrack(request.episode.playbackId, directory, texts).also { mutableSpeechTrack.value = it }
    }

    private fun onSpeechSegment(segment: SpeechAudioSegment) {
        val track = speechTrack.value?.let { it.copy(segments = it.segments + segment) } ?: return
        mutableSpeechTrack.value = track
        mutableState.value = state.value.copy(preparedFraction = track.preparedFraction)
        if (state.value.isPreparingSpeech) {
            if (track.durationMs > speechStartMs) startSpeech()
            return
        }
        // A player that still has to attach loads the whole track.
        val currentPlayer = player?.takeIf { pendingEpisode == null } ?: return
        val episode = state.value.episode ?: return
        currentPlayer.addMediaItem(episode.mediaItem(segment.file.toUri()))
        playNextSegment(currentPlayer)
    }

    private fun onSpeechGenerated() {
        val track = speechTrack.value?.takeIf { it.segments.isNotEmpty() }
        if (track == null) {
            onSpeechGenerationFailed()
            return
        }
        mutableSpeechTrack.value = track.copy(isComplete = true)
        mutableState.value = state.value.copy(isGeneratingSpeech = false)
        // With the playlist still loaded, a retry was waiting for more audio after everything was heard.
        val hasPlayed = player?.currentMediaItem?.mediaId == track.playbackId
        if (state.value.isPreparingSpeech && !hasPlayed) {
            speechStartMs = 0
            startSpeech()
        } else {
            mutableState.value = state.value.copy(isPreparingSpeech = false)
            settleAfterGeneration()
        }
    }

    private fun onSpeechGenerationFailed() {
        mutableState.value = state.value.copy(isGeneratingSpeech = false)
        if (state.value.isPreparingSpeech) showFailure() else settleAfterGeneration()
    }

    /** No player event follows the end of generation, so a player that already waits is resolved here. */
    private fun settleAfterGeneration() {
        val currentPlayer = player?.takeIf { pendingEpisode == null } ?: return
        if (currentPlayer.playbackState == Player.STATE_ENDED && !playNextSegment(currentPlayer)) {
            onAudioEnded(currentPlayer)
        }
        publishState()
    }

    /** ExoPlayer leaves its ended state only through a seek, even when the playlist has grown. */
    private fun playNextSegment(currentPlayer: Player): Boolean {
        val nextItem = currentPlayer.currentMediaItemIndex + 1
        if (currentPlayer.playbackState != Player.STATE_ENDED || nextItem >= currentPlayer.mediaItemCount) return false
        currentPlayer.seekTo(nextItem, 0)
        return true
    }

    private fun onAudioEnded(currentPlayer: Player) {
        val track = currentTrack()
        when {
            track == null || track.isComplete -> {
                completed = true
                state.value.episode?.let { positions.savePosition(it.playbackId, 0) }
            }
            !state.value.isGeneratingSpeech && !state.value.failed -> {
                savePosition()
                speechStartMs = track.durationMs
                showFailure()
                currentPlayer.pause()
            }
        }
    }

    private fun showFailure() {
        mutableState.value = state.value.copy(
            isPlaying = false,
            isLoading = false,
            isPreparingSpeech = false,
            isGeneratingSpeech = false,
            canSeek = false,
            failed = true,
        )
    }

    private fun startSpeech() {
        pendingEpisode = state.value.episode
        mutableState.value = state.value.copy(isPreparingSpeech = false, isLoading = state.value.isPlaying)
        if (player != null) preparePendingEpisode() else startPlaybackService()
    }

    private fun cancelSpeechPreparation() {
        speechGeneration++
        speechJob?.cancel()
        speechJob = null
    }

    private fun deleteSpeechTrack() {
        speechTrack.value?.directory?.deleteRecursively()
        mutableSpeechTrack.value = null
    }

    private fun currentTrack(): SpeechTrack? =
        speechTrack.value?.takeIf { it.playbackId == state.value.episode?.playbackId }

    private fun articlePosition(currentPlayer: Player, track: SpeechTrack): Long =
        track.startOf(currentPlayer.currentMediaItemIndex) + currentPlayer.currentPosition.coerceAtLeast(0)

    internal fun openExternal(context: Context, opener: AudioUrlOpener, url: String, failedLabel: String) {
        pause()
        if (!opener.open(url)) Toast.makeText(context, failedLabel, Toast.LENGTH_SHORT).show()
    }

    fun playEpisode(episode: AudioEpisode) {
        if (episode.kind != AudioSourceKind.PODCAST || AudioEnclosure.validatedUrl(episode.url) == null) return
        cancelSpeechPreparation()
        savePosition()
        if (speechTrack.value?.isComplete == false) {
            // ExoPlayer must let go of the segments before their files disappear, or it reports an error.
            player?.stop()
            player?.clearMediaItems()
            deleteSpeechTrack()
        }
        if (state.value.episode?.playbackId == episode.playbackId && state.value.episode?.url == episode.url) {
            togglePlayback()
            return
        }
        completed = false
        hasValidPosition = false
        pendingEpisode = episode
        mutableState.value = AudioPlaybackState(
            episode = episode,
            isPlaying = true,
            isLoading = true,
            playbackSpeed = selectedSpeed,
        )
        if (player != null) {
            preparePendingEpisode()
        } else {
            startPlaybackService()
        }
    }

    internal fun attach(player: Player) {
        if (this.player === player) return
        listener?.let { this.player?.removeListener(it) }
        ticker?.cancel()
        this.player = player
        val newListener = playerListener(player)
        listener = newListener
        player.addListener(newListener)
        player.setPlaybackSpeed(selectedSpeed.rate)
        preparePendingEpisode()
        ticker = scope.launch {
            var ticks = 0
            while (true) {
                delay(TICK_MS)
                publishState()
                ticks++
                if (ticks % SAVE_TICKS == 0) savePosition()
            }
        }
    }

    internal fun detach(expectedPlayer: Player? = player) {
        if (player !== expectedPlayer) return
        savePosition()
        cancelSpeechPreparation()
        ticker?.cancel()
        ticker = null
        listener?.let { player?.removeListener(it) }
        listener = null
        player?.clearMediaItems()
        player = null
        pendingEpisode = null
        mutableState.value = AudioPlaybackState(playbackSpeed = selectedSpeed)
        deleteSpeechTrack()
        speechRequest = null
    }

    private fun preparePendingEpisode() {
        val episode = pendingEpisode ?: return
        val currentPlayer = player ?: return
        val shouldPlay = state.value.isPlaying
        val track = currentTrack()
        if (track != null) {
            // A mode chosen for a podcast would otherwise apply to single segments.
            currentPlayer.repeatMode = Player.REPEAT_MODE_OFF
            currentPlayer.shuffleModeEnabled = false
            val (item, positionMs) = track.locate(speechStartMs)
            currentPlayer.setMediaItems(track.segments.map { episode.mediaItem(it.file.toUri()) }, item, positionMs)
        } else {
            val uri = episode.url.toUri().normalizeScheme()
            currentPlayer.setMediaItem(episode.mediaItem(uri), positions.getPosition(episode.playbackId))
        }
        currentPlayer.prepare()
        pendingEpisode = null
        if (shouldPlay) currentPlayer.play() else currentPlayer.pause()
    }

    /** Speech segments share the identity and metadata of their article. */
    private fun AudioEpisode.mediaItem(uri: Uri): MediaItem = MediaItem.Builder()
        .setMediaId(playbackId)
        .setUri(uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(feedName)
                .setArtworkUri(artworkUrl?.toUri())
                .build(),
        )
        .build()

    fun togglePlayback() {
        if (state.value.isPreparingSpeech) {
            mutableState.value = state.value.copy(isPlaying = !state.value.isPlaying)
            return
        }
        if (state.value.failed && state.value.episode?.kind == AudioSourceKind.SPEECH) {
            speechRequest?.let(::retrySpeech)
            return
        }
        val currentPlayer = player
        if (currentPlayer == null) {
            val episode = state.value.episode ?: return
            pendingEpisode = episode
            if (state.value.isPlaying) {
                pause()
            } else {
                val retryServiceStart = state.value.failed
                mutableState.value = state.value.copy(isPlaying = true, isLoading = true, failed = false)
                if (retryServiceStart) startPlaybackService()
            }
            return
        }
        if (currentPlayer.currentMediaItem == null) {
            pendingEpisode = state.value.episode
            if (state.value.isPlaying) {
                pause()
            } else {
                mutableState.value = state.value.copy(isPlaying = true, isLoading = true, failed = false)
                preparePendingEpisode()
            }
            return
        }
        if (currentPlayer.playWhenReady && !state.value.failed && !completed) {
            pause()
        } else {
            if (completed) {
                completed = false
                seekTo(currentPlayer, 0)
            }
            if (state.value.failed) {
                mutableState.value = state.value.copy(failed = false)
                currentPlayer.prepare()
            }
            currentPlayer.play()
        }
    }

    fun pause() {
        mutableState.value = state.value.copy(isPlaying = false, isLoading = state.value.isPreparingSpeech)
        player?.pause()
        savePosition()
    }

    fun setPlaybackSpeed(speed: AudioPlaybackSpeed) {
        selectedSpeed = speed
        mutableState.value = state.value.copy(playbackSpeed = speed)
        player?.setPlaybackSpeed(speed.rate)
    }

    private fun startPlaybackService() {
        try {
            context.startService(Intent(context, AudioPlaybackService::class.java))
        } catch (_: IllegalStateException) {
            onServiceRefused()
        } catch (_: SecurityException) {
            onServiceRefused()
        }
    }

    private fun onServiceRefused() {
        cancelSpeechPreparation()
        pendingEpisode = null
        showFailure()
    }

    fun seek(positionMs: Long) {
        val currentPlayer = player ?: return
        if (!state.value.canSeek) return
        completed = false
        hasValidPosition = true
        val target = positionMs.coerceIn(0, state.value.durationMs)
        seekTo(currentPlayer, target)
        savePosition()
        publishState()
    }

    private fun seekTo(currentPlayer: Player, positionMs: Long) {
        val track = currentTrack()
        if (track == null) {
            currentPlayer.seekTo(positionMs)
            return
        }
        val (item, itemPositionMs) = track.locate(positionMs)
        currentPlayer.seekTo(item, itemPositionMs)
    }

    fun close() {
        cancelSpeechPreparation()
        savePosition()
        pendingEpisode = null
        player?.stop()
        player?.clearMediaItems()
        mutableState.value = AudioPlaybackState(playbackSpeed = selectedSpeed)
        detach()
        context.stopService(Intent(context, AudioPlaybackService::class.java))
    }

    fun savePosition() {
        val episode = state.value.episode ?: return
        val currentPlayer = player ?: return
        // A replacement may update the UI before the old player's final callback is delivered.
        if (currentPlayer.currentMediaItem?.mediaId != episode.playbackId || (!hasValidPosition && !completed)) return
        val track = currentTrack()
        // Without its track, the position inside one segment says nothing about the article.
        if (episode.kind == AudioSourceKind.SPEECH && track == null) return
        positions.savePosition(
            episode.playbackId,
            if (completed) 0 else positionMs(currentPlayer, track),
            durationMs(currentPlayer, track),
        )
    }

    private fun positionMs(currentPlayer: Player, track: SpeechTrack?): Long =
        track?.let { articlePosition(currentPlayer, it) } ?: currentPlayer.currentPosition.coerceAtLeast(0)

    private fun canSeek(currentPlayer: Player, track: SpeechTrack?, failed: Boolean): Boolean =
        if (track != null) {
            track.isComplete && !failed
        } else {
            currentPlayer.isCurrentMediaItemSeekable && currentPlayer.duration > 0
        }

    /** The total of an unfinished article is unknown, so it is reported as 0. */
    private fun durationMs(currentPlayer: Player, track: SpeechTrack?): Long = when {
        track == null -> currentPlayer.duration.coerceAtLeast(0)
        track.isComplete -> track.durationMs
        else -> 0
    }

    private fun publishState() {
        if (state.value.isPreparingSpeech || pendingEpisode != null) return
        val currentPlayer = player ?: return
        val episode = state.value.episode ?: return
        if (currentPlayer.currentMediaItem?.mediaId != episode.playbackId) return
        val track = currentTrack()
        val failed = currentPlayer.playerError != null || state.value.failed
        val hasEnded = currentPlayer.playbackState == Player.STATE_ENDED
        val isWaiting = hasEnded && track?.isComplete == false && !failed
        val positionMs = positionMs(currentPlayer, track)
        mutableState.value = state.value.copy(
            isPlaying = currentPlayer.playWhenReady && (!hasEnded || isWaiting) && !failed,
            isLoading = currentPlayer.playbackState == Player.STATE_BUFFERING || isWaiting,
            positionMs = if (completed) 0 else positionMs,
            durationMs = durationMs(currentPlayer, track),
            canSeek = canSeek(currentPlayer, track, failed),
            failed = failed,
        )
    }

    private companion object {
        const val TICK_MS = 1000L
        const val SAVE_TICKS = 5
    }
}

private data class SpeechRequest(val article: ReaderModeData, val title: String, val contentKey: String) {
    val episode: AudioEpisode = AudioEpisode(
        itemId = article.id.id,
        url = "",
        title = title,
        feedName = article.siteName,
        artworkUrl = article.audioImageUrl,
        kind = AudioSourceKind.SPEECH,
        contentKey = contentKey,
    )
}

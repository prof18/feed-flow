package com.prof18.feedflow.android.audio

import androidx.media3.common.C
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The player that the media session sees. ExoPlayer holds one playlist item per speech segment; the notification
 * must show one article instead. Podcasts pass through unchanged.
 */
@UnstableApi
internal class SpeechSessionPlayer(
    private val exoPlayer: Player,
    private val audioPlayer: AndroidAudioPlayer,
    scope: CoroutineScope,
) : ForwardingSimpleBasePlayer(exoPlayer) {
    init {
        scope.launch {
            combine(
                audioPlayer.speechTrack,
                audioPlayer.state.map { it.failed }.distinctUntilChanged(),
            ) { _, _ -> }.collect { invalidateState() }
        }
    }

    override fun getState(): State {
        val base = super.getState()
        val track = selectedTrack() ?: return base
        val failed = audioPlayer.state.value.failed
        val canSeek = track.isComplete && !failed
        val start = track.startOf(exoPlayer.currentMediaItemIndex)
        val article = MediaItemData.Builder(track.playbackId)
            .setMediaItem(checkNotNull(exoPlayer.currentMediaItem))
            .setDurationUs(if (track.isComplete) Util.msToUs(track.durationMs) else C.TIME_UNSET)
            .setIsSeekable(canSeek)
            .build()
        val builder = base.buildUpon()
            .setPlaylist(listOf(article))
            .setCurrentMediaItemIndex(0)
            .setContentPositionMs { start + base.contentPositionMsSupplier.get() }
            .setContentBufferedPositionMs { start + base.contentBufferedPositionMsSupplier.get() }
            .setAvailableCommands(speechCommands(base.availableCommands, canSeek))
        val isWaiting = base.playbackState == Player.STATE_ENDED && !track.isComplete && !failed
        // Media3 keeps the service in the foreground while it buffers, but not after playback ended.
        if (isWaiting) builder.setPlaybackState(Player.STATE_BUFFERING)
        return builder.withArticleDiscontinuity(base, start).build()
    }

    override fun handleSeek(
        mediaItemIndex: Int,
        positionMs: Long,
        seekCommand: @Player.Command Int,
    ): ListenableFuture<*> {
        if (selectedTrack() == null) return super.handleSeek(mediaItemIndex, positionMs, seekCommand)
        audioPlayer.seek(if (positionMs == C.TIME_UNSET) 0 else positionMs)
        return Futures.immediateVoidFuture()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        val state = audioPlayer.state.value
        if (!playWhenReady || !state.failed || state.episode?.kind != AudioSourceKind.SPEECH) {
            return super.handleSetPlayWhenReady(playWhenReady)
        }
        audioPlayer.togglePlayback()
        return Futures.immediateVoidFuture()
    }

    private fun selectedTrack(): SpeechTrack? =
        audioPlayer.speechTrack.value?.takeIf { it.playbackId == exoPlayer.currentMediaItem?.mediaId }

    /** Moving to the next segment is not a jump in the article; a seek is, at its article position. */
    private fun State.Builder.withArticleDiscontinuity(base: State, start: Long): State.Builder = when {
        !base.hasPositionDiscontinuity -> this
        base.positionDiscontinuityReason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION ->
            clearPositionDiscontinuity()
        else -> setPositionDiscontinuity(base.positionDiscontinuityReason, start + base.discontinuityPositionMs)
    }

    private fun speechCommands(commands: Player.Commands, canSeek: Boolean): Player.Commands {
        val builder = commands.buildUpon().removeAll(
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            Player.COMMAND_SET_MEDIA_ITEM,
            Player.COMMAND_CHANGE_MEDIA_ITEMS,
            Player.COMMAND_SET_REPEAT_MODE,
            Player.COMMAND_SET_SHUFFLE_MODE,
        )
        // ExoPlayer withdraws seeking while it opens the next segment, but the article stays seekable.
        SEEK_COMMANDS.forEach { command -> if (canSeek) builder.add(command) else builder.remove(command) }
        return builder.build()
    }

    private companion object {
        val SEEK_COMMANDS = listOf(
            Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
            Player.COMMAND_SEEK_TO_MEDIA_ITEM,
            Player.COMMAND_SEEK_BACK,
            Player.COMMAND_SEEK_FORWARD,
        )
    }
}

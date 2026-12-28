import AVFoundation
import Foundation

extension AudioPlaybackController {
    var speechTrack: SpeechTrack? {
        speechBuilder.track
    }

    /// The position in the whole episode, or nil while the player has no audio that is ready.
    var playerPosition: Double? {
        guard let item = player.currentItem, item.status == .readyToPlay else { return nil }
        let itemPosition = AudioPlaybackProgress.seconds(player.currentTime().seconds)
        guard episode?.kind == .speech else { return itemPosition }
        guard let speechTrack, let segment = speechQueue.segment(of: item) else { return nil }
        return speechTrack.start(of: segment) + itemPosition
    }

    func beginPlaybackIfReady() {
        guard wantsPlayback, !isPreparing else { return }
        if episode?.kind == .speech {
            guard !isSeeking, !speechQueue.isEmpty else { return }
        } else {
            guard player.currentItem?.status == .readyToPlay else { return }
        }
        player.defaultRate = Float(selectedPlaybackSpeed)
        player.play()
    }

    func fillSpeechQueue() {
        guard let speechTrack else { return }
        let wasEmpty = speechQueue.fill(from: speechTrack, into: player) { [weak self] queued, event in
            self?.handle(event, of: queued)
        }
        if wasEmpty {
            beginPlaybackIfReady()
        }
    }

    /// Decides what a queue that ran out of segments means. No player event follows the end of generation.
    func settleSpeechQueue() {
        guard speechQueue.isEmpty, let speechTrack else { return }
        if speechTrack.isComplete {
            finishPlayback()
        } else if isGeneratingSpeech {
            updatePlaybackState()
        } else {
            failPlayback()
        }
    }

    func deleteSpeechTrack() {
        speechBuilder.deleteTrack()
        speechQueue.rewind()
    }
}

import AVFoundation
import Foundation

/// Reports the playback state and the clock of a player for as long as it exists.
@MainActor
final class PlayerStateObserver {
    enum Event {
        case timeControlStatusChanged
        case timeElapsed
    }

    private let player: AVQueuePlayer
    private var playbackObserver: NSKeyValueObservation?
    // Safe: only changed on the main actor, and deinit has exclusive access.
    private nonisolated(unsafe) var timeObserver: Any?

    init(player: AVQueuePlayer, onEvent: @escaping @MainActor @Sendable (AVQueuePlayer, Event) -> Void) {
        self.player = player
        playbackObserver = player.observe(\.timeControlStatus, options: [.new]) { [weak player] _, _ in
            Task { @MainActor in
                guard let player else { return }
                onEvent(player, .timeControlStatusChanged)
            }
        }
        timeObserver = player.addPeriodicTimeObserver(
            forInterval: CMTime(seconds: 1, preferredTimescale: 600), queue: .main
        ) { [weak player] _ in
            Task { @MainActor in
                guard let player else { return }
                onEvent(player, .timeElapsed)
            }
        }
    }

    deinit {
        if let timeObserver {
            player.removeTimeObserver(timeObserver)
        }
    }
}

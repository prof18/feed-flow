import AVFoundation
import Foundation

/// One speech segment in the player's queue. It observes its player item for as long as it exists.
@MainActor
final class QueuedSpeechItem {
    enum Event {
        case ready
        case ended
        case failed
    }

    let item: AVPlayerItem
    let segment: Int
    private var statusObserver: NSKeyValueObservation?
    // Safe: only changed on the main actor, and deinit has exclusive access.
    private nonisolated(unsafe) var observers: [NSObjectProtocol] = []

    init(url: URL, segment: Int, onEvent: @escaping @MainActor @Sendable (QueuedSpeechItem, Event) -> Void) {
        item = AVPlayerItem(url: url)
        item.audioTimePitchAlgorithm = .spectral
        self.segment = segment
        let send: @MainActor @Sendable (Event) -> Void = { [weak self] event in
            guard let self else { return }
            onEvent(self, event)
        }
        // AVQueuePlayer skips an item that fails to load and posts no notification for it.
        statusObserver = item.observe(\.status, options: [.initial, .new]) { item, _ in
            let status = item.status
            Task { @MainActor in
                if status == .readyToPlay {
                    send(.ready)
                }
                if status == .failed {
                    send(.failed)
                }
            }
        }
        let events: [(Notification.Name, Event)] = [
            (.AVPlayerItemDidPlayToEndTime, .ended), (.AVPlayerItemFailedToPlayToEndTime, .failed)
        ]
        observers = events.map { name, event in
            NotificationCenter.default.addObserver(forName: name, object: item, queue: .main) { _ in
                Task { @MainActor in send(event) }
            }
        }
    }

    deinit {
        observers.forEach(NotificationCenter.default.removeObserver)
    }
}

import AVFoundation
import Foundation

/// Reports what happens to one player item for as long as it exists.
@MainActor
final class PlayerItemObserver {
    enum Event {
        case statusChanged
        case durationChanged
        case ended
        case failed
    }

    private var statusObserver: NSKeyValueObservation?
    private var durationObserver: NSKeyValueObservation?
    // Safe: only changed on the main actor, and deinit has exclusive access.
    private nonisolated(unsafe) var observers: [NSObjectProtocol] = []

    init(item: AVPlayerItem, onEvent: @escaping @MainActor @Sendable (AVPlayerItem, Event) -> Void) {
        statusObserver = item.observe(\.status, options: [.initial, .new]) { [weak item] _, _ in
            Task { @MainActor in
                guard let item else { return }
                onEvent(item, .statusChanged)
            }
        }
        durationObserver = item.observe(\.duration, options: [.initial, .new]) { [weak item] _, _ in
            Task { @MainActor in
                guard let item else { return }
                onEvent(item, .durationChanged)
            }
        }
        let events: [(Notification.Name, Event)] = [
            (.AVPlayerItemDidPlayToEndTime, .ended), (.AVPlayerItemFailedToPlayToEndTime, .failed)
        ]
        observers = events.map { name, event in
            NotificationCenter.default.addObserver(forName: name, object: item, queue: .main) { _ in
                Task { @MainActor in onEvent(item, event) }
            }
        }
    }

    deinit {
        observers.forEach(NotificationCenter.default.removeObserver)
    }
}

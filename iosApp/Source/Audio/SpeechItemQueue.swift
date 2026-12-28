import AVFoundation
import Foundation

/// The speech segments in the player's queue, and where the queue continues in the track.
@MainActor
final class SpeechItemQueue {
    private var items: [QueuedSpeechItem] = []
    /// The next segment of the track that enters the player's queue.
    private(set) var nextSegment = 0
    /// Where the first queued segment starts, once it is ready.
    private var itemStart = 0.0

    var isEmpty: Bool {
        items.isEmpty
    }

    func index(of queued: QueuedSpeechItem) -> Int? {
        items.firstIndex { $0 === queued }
    }

    /// The segment of the track that a player item plays.
    func segment(of item: AVPlayerItem) -> Int? {
        items.first { $0.item === item }?.segment
    }

    func removeAll() {
        items.removeAll()
    }

    func remove(at index: Int) {
        items.remove(at: index)
    }

    /// Makes the next fill start at a segment, and the first item at a position inside it.
    func restart(at location: (segment: Int, position: Double)) {
        (nextSegment, itemStart) = location
    }

    /// Makes the next fill start at the first segment.
    func rewind() {
        nextSegment = 0
    }

    /// Keeps a few segments queued, because every queued item can start loading.
    /// Returns whether the queue was empty before.
    func fill(
        from track: SpeechTrack,
        into player: AVQueuePlayer,
        onEvent: @escaping @MainActor @Sendable (QueuedSpeechItem, QueuedSpeechItem.Event) -> Void
    ) -> Bool {
        let wasEmpty = items.isEmpty
        while items.count < 3, nextSegment < track.segments.count {
            let queued = QueuedSpeechItem(
                url: track.segments[nextSegment].url, segment: nextSegment, onEvent: onEvent
            )
            items.append(queued)
            player.insert(queued.item, after: nil)
            nextSegment += 1
        }
        return wasEmpty
    }

    /// An item accepts a seek with a completion handler only once it is ready.
    /// Calls `onFinished` unless the seek was interrupted or the item left the front of the queue.
    func seekFirst(_ queued: QueuedSpeechItem, onFinished: @escaping @MainActor @Sendable () -> Void) {
        let start = CMTime(seconds: itemStart, preferredTimescale: 600)
        queued.item.seek(to: start) { [weak self, weak queued] finished in
            Task { @MainActor in
                guard let self, let queued, finished, self.items.first === queued else { return }
                onFinished()
            }
        }
    }
}

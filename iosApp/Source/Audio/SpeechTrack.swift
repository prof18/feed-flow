import Foundation

/// The speech audio of one article. It grows by one segment at a time while the article is synthesised.
struct SpeechTrack {
    let playbackId: String
    let directory: URL
    let texts: [String]
    var segments: [SpeechAudioSegment] = []
    var isComplete = false

    var duration: Double {
        start(of: segments.count)
    }

    /// The first text that still needs audio.
    var nextIndex: Int {
        segments.last.map { $0.index + 1 } ?? 0
    }

    /// How much of the text has audio, from 0 to 1.
    var preparedFraction: Double {
        let total = texts.reduce(0) { $0 + $1.count }
        return Double(texts.prefix(nextIndex).reduce(0) { $0 + $1.count }) / Double(max(total, 1))
    }

    var hasAllFiles: Bool {
        ([directory] + segments.map(\.url)).allSatisfy { FileManager.default.fileExists(atPath: $0.path) }
    }

    func start(of segment: Int) -> Double {
        segments.prefix(segment).reduce(0) { $0 + $1.duration }
    }

    /// Returns the segment and the position inside it. The track must have a segment.
    func locate(_ position: Double) -> (segment: Int, position: Double) {
        var start = 0.0
        for (index, segment) in segments.enumerated() {
            if position < start + segment.duration {
                return (index, position - start)
            }
            start += segment.duration
        }
        let last = segments.count - 1
        return (last, segments[last].duration)
    }
}

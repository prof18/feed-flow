import Foundation

/// Synthesises the speech track of one article at a time, and keeps it until it is deleted.
@MainActor
final class SpeechTrackBuilder {
    enum Event {
        /// The track has one more segment.
        case segmentAdded
        case finished
        case failed
    }

    private(set) var track: SpeechTrack?
    private let generator: SpeechAudioGenerating
    private let text: (String?, String) async throws -> [String]
    private var task: Task<Void, Never>?
    private var generation = UUID()

    init(generator: SpeechAudioGenerating, text: @escaping (String?, String) async throws -> [String]) {
        self.generator = generator
        self.text = text
    }

    /// Synthesises every text the track still misses, creating the track first when there is none.
    /// No event follows `cancel()`. The task holds `onEvent` until the generation ends.
    func generate(_ request: SpeechPlaybackRequest, onEvent: @escaping @MainActor @Sendable (Event) -> Void) {
        let generation = self.generation
        task = Task { [weak self] in
            guard let self else { return }
            do {
                guard let track = try await self.currentOrNewTrack(for: request, generation: generation) else { return }
                try await self.generator.generateSegments(
                    SpeechGenerationRequest(
                        texts: track.texts,
                        languageTag: request.languageTag,
                        directory: track.directory,
                        firstIndex: track.nextIndex
                    )
                ) { segment in
                    guard self.generation == generation else { return }
                    self.track?.segments.append(segment)
                    onEvent(.segmentAdded)
                }
                guard self.generation == generation else { return }
                onEvent(.finished)
            } catch {
                guard self.generation == generation else { return }
                onEvent(.failed)
            }
        }
    }

    func cancel() {
        generation = UUID()
        task?.cancel()
        task = nil
    }

    func markComplete() {
        track?.isComplete = true
    }

    func deleteTrack() {
        if let track {
            try? FileManager.default.removeItem(at: track.directory)
        }
        track = nil
    }

    private func currentOrNewTrack(for request: SpeechPlaybackRequest, generation: UUID) async throws -> SpeechTrack? {
        if let track {
            return track
        }
        let texts = try await text(request.title, request.content)
        guard self.generation == generation else { return nil }
        let newTrack = try SpeechTrack(
            playbackId: request.episode.playbackId,
            directory: generator.createOutputDirectory(),
            texts: texts
        )
        track = newTrack
        return newTrack
    }
}

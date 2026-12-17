import Foundation

/// Lets a test deliver segments, completion and failure for each request, also after the request was replaced.
@MainActor
final class TestSpeechAudioGenerator: SpeechAudioGenerating {
    private(set) var requests: [SpeechGenerationRequest] = []
    private(set) var directories: [URL] = []
    private var callbacks: [@MainActor (SpeechAudioSegment) throws -> Void] = []
    private var nextIndexes: [Int] = []
    private var continuations: [CheckedContinuation<Void, Error>?] = []

    func createOutputDirectory() throws -> URL {
        let directory = FileManager.default.temporaryDirectory
            .appendingPathComponent("test-speech-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        directories.append(directory)
        return directory
    }

    func generateSegments(
        _ request: SpeechGenerationRequest,
        onSegment: @escaping @MainActor (SpeechAudioSegment) throws -> Void
    ) async throws {
        requests.append(request)
        callbacks.append(onSegment)
        nextIndexes.append(request.firstIndex)
        continuations.append(nil)
        let index = requests.count - 1
        try await withCheckedThrowingContinuation { continuations[index] = $0 }
    }

    /// Writes a silent audio file and delivers it as the next segment of the request.
    @discardableResult
    func emit(request index: Int = 0, seconds: Double = 6) throws -> URL {
        let url = try writeNextSegment(request: index, seconds: seconds)
        try deliver(url, request: index, seconds: seconds)
        return url
    }

    /// Delivers a segment whose file is gone.
    func emitMissingFile(request index: Int = 0, seconds: Double = 6) throws {
        let url = try writeNextSegment(request: index, seconds: seconds)
        try FileManager.default.removeItem(at: url)
        try deliver(url, request: index, seconds: seconds)
    }

    func complete(request index: Int = 0) {
        takeContinuation(index)?.resume()
    }

    func fail(request index: Int = 0) {
        takeContinuation(index)?.resume(throwing: SpeechAudioGenerationError.synthesisFailed)
    }

    func waitForRequestCount(_ count: Int) async throws {
        for _ in 0 ..< 10000 {
            if continuations.count >= count, continuations[count - 1] != nil {
                return
            }
            await Task.yield()
        }
        throw SpeechAudioGenerationError.timedOut
    }

    private func writeNextSegment(request index: Int, seconds: Double) throws -> URL {
        let directory = requests[index].directory
        // A replaced request may deliver its late segment after its directory was deleted.
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        let url = directory.appendingPathComponent("segment-\(nextIndexes[index]).wav")
        try AudioTestWaveFile.write(to: url, seconds: seconds)
        return url
    }

    private func deliver(_ url: URL, request index: Int, seconds: Double) throws {
        let segment = SpeechAudioSegment(index: nextIndexes[index], url: url, duration: seconds)
        nextIndexes[index] += 1
        try callbacks[index](segment)
    }

    private func takeContinuation(_ index: Int) -> CheckedContinuation<Void, Error>? {
        guard continuations.indices.contains(index) else { return nil }
        defer { continuations[index] = nil }
        return continuations[index]
    }
}

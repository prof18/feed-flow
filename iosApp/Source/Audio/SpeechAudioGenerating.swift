import Foundation

@MainActor
protocol SpeechAudioGenerating {
    func createOutputDirectory() throws -> URL
    /// Calls `onSegment` for each text as soon as its audio file is complete. Blank and silent texts are skipped.
    func generateSegments(
        _ request: SpeechGenerationRequest,
        onSegment: @escaping @MainActor (SpeechAudioSegment) throws -> Void
    ) async throws
}

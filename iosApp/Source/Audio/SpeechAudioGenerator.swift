import AVFoundation
import Foundation
import OSLog

@MainActor
final class SpeechAudioGenerator: SpeechAudioGenerating {
    private static let maximumBytes: Int64 = 256 * 1_024 * 1_024
    private static let segmentTimeout: Duration = .seconds(60)
    private static let logger = Logger(subsystem: Bundle.main.bundleIdentifier ?? "FeedFlow", category: "SpeechAudio")

    private let synthesizerFactory: @MainActor () -> SpeechSynthesizerDriving
    private let writerFactory: @MainActor (URL, AVAudioFormat) throws -> SpeechAudioWriting
    private let voiceAvailable: () async -> Bool
    private let languageDetector: @Sendable (String) async -> String?
    private var generationID = UUID()
    private var cleanedTemporaryFiles = false
    private var activeSynthesizer: SpeechSynthesizerDriving?
    private var activeGenerationID: UUID?

    init(
        synthesizerFactory: @escaping @MainActor () -> SpeechSynthesizerDriving = { NativeSpeechSynthesizer() },
        writerFactory: @escaping @MainActor (URL, AVAudioFormat) throws -> SpeechAudioWriting = { url, format in
            try NativeSpeechAudioWriter(url: url, format: format)
        },
        voiceAvailable: @escaping () async -> Bool = { true },
        languageDetector: @escaping @Sendable (String) async -> String? = { await SpeechLanguageDetector.detect($0) }
    ) {
        self.synthesizerFactory = synthesizerFactory
        self.writerFactory = writerFactory
        self.voiceAvailable = voiceAvailable
        self.languageDetector = languageDetector
    }

    func createOutputDirectory() throws -> URL {
        if !cleanedTemporaryFiles {
            let previousDirectories = try FileManager.default.contentsOfDirectory(
                at: FileManager.default.temporaryDirectory, includingPropertiesForKeys: nil
            )
            for previous in previousDirectories where previous.lastPathComponent.hasPrefix("reader-speech-") {
                try FileManager.default.removeItem(at: previous)
            }
            cleanedTemporaryFiles = true
        }
        let directory = FileManager.default.temporaryDirectory
            .appendingPathComponent("reader-speech-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        return directory
    }

    func generateSegments(
        _ request: SpeechGenerationRequest,
        onSegment: @escaping @MainActor (SpeechAudioSegment) throws -> Void
    ) async throws {
        generationID = UUID()
        let requestID = generationID
        let startedAt = ContinuousClock.now
        var requestSynthesizer: SpeechSynthesizerDriving?
        defer {
            if activeGenerationID == requestID {
                activeSynthesizer = nil
                activeGenerationID = nil
            }
        }

        do {
            var bytes = try Self.audioBytes(in: request.directory)
            try await withTimeout {
                guard await self.voiceAvailable() else { throw SpeechAudioGenerationError.voiceUnavailable }
                try self.checkIsCurrent(requestID)
                self.activeSynthesizer?.stop()
                let synthesizer = self.synthesizerFactory()
                requestSynthesizer = synthesizer
                self.activeSynthesizer = synthesizer
                self.activeGenerationID = requestID
                try await synthesizer.prepare(languageTag: self.languageTag(for: request))
            }
            guard let synthesizer = requestSynthesizer else { throw SpeechAudioGenerationError.synthesisFailed }
            var segmentCount = 0
            for (index, text) in request.texts.enumerated().dropFirst(request.firstIndex)
                where !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                try checkIsCurrent(requestID)
                // A cancelled run still deletes its unfinished file, so Retry must not write to the same one.
                let url = request.directory.appendingPathComponent("segment-\(index)-\(UUID().uuidString).caf")
                let output = try await synthesize(
                    text, to: url, with: synthesizer, requestID: requestID, byteLimit: Self.maximumBytes - bytes
                )
                guard output.duration > 0 else { continue }
                bytes += output.bytes
                segmentCount += 1
                if segmentCount == 1 {
                    Self.logger.info("First segment: elapsedMs=\(Self.elapsedMs(since: startedAt), privacy: .public)")
                }
                try onSegment(SpeechAudioSegment(index: index, url: url, duration: output.duration))
            }
            try checkIsCurrent(requestID)
            Self.logger.info("Speech generation: elapsedMs=\(Self.elapsedMs(since: startedAt), privacy: .public)")
            Self.logger.info("bytes=\(bytes, privacy: .public); segments=\(segmentCount, privacy: .public)")
        } catch {
            if generationID == requestID {
                generationID = UUID()
            }
            requestSynthesizer?.stop()
            throw error
        }
    }

    private func languageTag(for request: SpeechGenerationRequest) async -> String? {
        if let languageTag = request.languageTag {
            return languageTag
        }
        return await languageDetector(Self.languageSample(from: request.texts))
    }

    /// Writes one text to `url`. The file is complete when this returns, and removed when it throws.
    private func synthesize(
        _ text: String,
        to url: URL,
        with synthesizer: SpeechSynthesizerDriving,
        requestID: UUID,
        byteLimit: Int64
    ) async throws -> (duration: Double, bytes: Int64) {
        var writer: SpeechAudioWriting?
        var bytes: Int64 = 0
        var duration = 0.0
        do {
            try await withTimeout {
                let utteranceFinished = try await synthesizer.synthesize(text) { buffer in
                    guard self.generationID == requestID, buffer.frameLength > 0 else { return }
                    if writer == nil {
                        writer = try self.writerFactory(url, buffer.format)
                    }
                    let bytesPerFrame = buffer.format.streamDescription.pointee.mBytesPerFrame
                    let frameBytes = Int64(buffer.frameLength) * Int64(bytesPerFrame)
                    guard bytes <= byteLimit - frameBytes else { throw SpeechAudioGenerationError.outputTooLarge }
                    try writer?.append(buffer)
                    bytes += frameBytes
                    duration += Double(buffer.frameLength) / buffer.format.sampleRate
                }
                guard utteranceFinished else { throw SpeechAudioGenerationError.synthesisFailed }
            }
            try checkIsCurrent(requestID)
            try writer?.finish()
            return (duration, bytes)
        } catch {
            try? FileManager.default.removeItem(at: url)
            throw error
        }
    }

    private func checkIsCurrent(_ requestID: UUID) throws {
        try Task.checkCancellation()
        guard generationID == requestID else { throw CancellationError() }
    }

    /// Retry continues in a directory that already holds segments, which count towards the limit.
    private static func audioBytes(in directory: URL) throws -> Int64 {
        try FileManager.default.contentsOfDirectory(at: directory, includingPropertiesForKeys: [.fileSizeKey])
            .reduce(0) { try $0 + Int64($1.resourceValues(forKeys: [.fileSizeKey]).fileSize ?? 0) }
    }

    private static func elapsedMs(since start: ContinuousClock.Instant) -> Int64 {
        Int64((ContinuousClock.now - start) / .milliseconds(1))
    }

    private nonisolated static func languageSample(from segments: [String]) -> String {
        var sample = ""
        for segment in segments {
            let candidate = sample.isEmpty ? segment : " \(segment)"
            let remaining = 4_000 - sample.count
            guard remaining > 0 else { break }
            sample += String(candidate.prefix(remaining))
        }
        return sample
    }

    /// Voice discovery can synchronously wait on system services; keep it off the main actor.
    private func withTimeout<T: Sendable>(_ operation: @escaping @MainActor @Sendable () async throws -> T) async throws -> T {
        try await withThrowingTaskGroup(of: T.self) { group in
            group.addTask { try await operation() }
            group.addTask {
                try await Task.sleep(for: Self.segmentTimeout)
                throw SpeechAudioGenerationError.timedOut
            }
            guard let result = try await group.next() else { throw SpeechAudioGenerationError.synthesisFailed }
            group.cancelAll()
            return result
        }
    }
}

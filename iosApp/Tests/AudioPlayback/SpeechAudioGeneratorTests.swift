import AVFoundation
import XCTest

@MainActor
final class SpeechAudioGeneratorTests: XCTestCase {
    private let noDetectedLanguage: @Sendable (String) async -> String? = { _ in nil }
    private var directories: [URL] = []

    override func tearDown() async throws {
        directories.forEach { try? FileManager.default.removeItem(at: $0) }
        try await super.tearDown()
    }

    func testFirstSegmentIsPlayableWhileTheSecondIsStillSynthesized() async throws {
        let synth = TestSpeechSynthesizer()
        let generator = SpeechAudioGenerator(synthesizerFactory: { synth }, languageDetector: noDetectedLanguage)
        let directory = try generator.createOutputDirectory()
        defer { try? FileManager.default.removeItem(at: directory) }
        var segments: [SpeechAudioSegment] = []
        let task = Task {
            try await generator.generateSegments(request(["first", "second"], in: directory)) { segments.append($0) }
        }
        defer { task.cancel() }
        try await synth.waitForCallCount(1)
        try synth.finishCurrent(with: Self.buffer(frames: 8000))
        try await synth.waitForCallCount(2)

        let segment = try XCTUnwrap(segments.first, "The first segment must arrive before the second one is synthesized")
        XCTAssertEqual(segments.count, 1)
        XCTAssertEqual(segment.index, 0)
        XCTAssertEqual(segment.duration, 0.5, accuracy: 0.001)
        let file = try AVAudioFile(forReading: segment.url)
        XCTAssertEqual(Double(file.length) / file.processingFormat.sampleRate, 0.5, accuracy: 0.001)
    }

    func testFailureKeepsFinishedSegmentsAndRemovesThePartialFile() async throws {
        let synth = TestSpeechSynthesizer()
        let generator = SpeechAudioGenerator(synthesizerFactory: { synth }, languageDetector: noDetectedLanguage)
        let directory = try generator.createOutputDirectory()
        defer { try? FileManager.default.removeItem(at: directory) }
        var segments: [SpeechAudioSegment] = []
        let task = Task {
            try await generator.generateSegments(request(["first", "second"], in: directory)) { segments.append($0) }
        }
        defer { task.cancel() }
        try await synth.waitForCallCount(1)
        try synth.finishCurrent(with: Self.buffer(frames: 8000))
        try await synth.waitForCallCount(2)
        try synth.send(Self.buffer(frames: 8000))
        XCTAssertEqual(try files(in: directory).count, 2)
        synth.failCurrent()

        do {
            try await task.value
            XCTFail("Expected the synthesis failure")
        } catch SpeechAudioGenerationError.synthesisFailed {}
        XCTAssertEqual(try files(in: directory), segments.map(\.url.lastPathComponent))
        XCTAssertEqual(segments.count, 1)
    }

    func testGenerationStartsAtTheRequestedText() async throws {
        let synth = TestSpeechSynthesizer()
        let generator = SpeechAudioGenerator(synthesizerFactory: { synth }, languageDetector: noDetectedLanguage)
        let directory = try generator.createOutputDirectory()
        defer { try? FileManager.default.removeItem(at: directory) }
        var segments: [SpeechAudioSegment] = []
        let task = Task {
            try await generator.generateSegments(request(["first", "second"], in: directory, firstIndex: 1)) { segments.append($0) }
        }
        defer { task.cancel() }
        try await synth.waitForCallCount(1)
        try synth.finishCurrent(with: Self.buffer(frames: 8000))
        try await task.value

        XCTAssertEqual(synth.texts, ["second"])
        XCTAssertEqual(segments.map(\.index), [1])
    }

    func testCancellationStopsSynthesisAndRemovesPartialOutput() async throws {
        let synth = TestSpeechSynthesizer()
        let generator = SpeechAudioGenerator(
            synthesizerFactory: { synth },
            writerFactory: { url, format in
                synth.lastOutputPath = url.path
                return try TestSpeechAudioWriter(url: url, format: format)
            },
            voiceAvailable: { true }, languageDetector: noDetectedLanguage
        )
        let task = Task { try await generate(generator, ["one", "two"]) }
        try await synth.waitForCallCount(1)
        try synth.send(Self.buffer(frames: 32))
        task.cancel()
        do {
            _ = try await task.value
            XCTFail("Expected cancellation")
        } catch is CancellationError {
            XCTAssertTrue(synth.stopped)
        }
        XCTAssertFalse(FileManager.default.fileExists(atPath: synth.lastOutputPath ?? ""))
    }

    func testLateCallbackAfterCancellationIsRejected() async throws {
        let synth = TestSpeechSynthesizer()
        var testWriter: TestSpeechAudioWriter?
        let generator = SpeechAudioGenerator(
            synthesizerFactory: { synth },
            writerFactory: { url, format in
                let writer = try TestSpeechAudioWriter(url: url, format: format)
                testWriter = writer
                synth.lastOutputPath = url.path
                return writer
            },
            voiceAvailable: { true }, languageDetector: noDetectedLanguage
        )
        let task = Task { try await generate(generator, ["one"]) }
        try await synth.waitForCallCount(1)
        try synth.send(Self.buffer(frames: 16))
        let appendCountBeforeCancellation = testWriter?.appendCount
        task.cancel()
        _ = try? await task.value
        try synth.sendLate(Self.buffer(frames: 16))
        await Task.yield()
        XCTAssertEqual(testWriter?.appendCount, appendCountBeforeCancellation)
        XCTAssertFalse(FileManager.default.fileExists(atPath: synth.lastOutputPath ?? ""))
    }

    func testMissingVoiceFailsBeforeSynthesis() async {
        let synth = TestSpeechSynthesizer()
        let generator = SpeechAudioGenerator(synthesizerFactory: { synth }, voiceAvailable: { false }, languageDetector: noDetectedLanguage)
        do {
            _ = try await generate(generator, ["hello"])
            XCTFail("Expected voice failure")
        } catch SpeechAudioGenerationError.voiceUnavailable {
            XCTAssertTrue(synth.texts.isEmpty)
        } catch {
            XCTFail("Unexpected error: \(error)")
        }
    }

    func testDefaultAvailabilityUsesTheSynthesizersImplicitVoice() async throws {
        let synth = TestSpeechSynthesizer()
        let generator = SpeechAudioGenerator(synthesizerFactory: { synth }, languageDetector: noDetectedLanguage)
        let task = Task { try await generate(generator, ["hello"]) }
        try await synth.waitForCallCount(1)
        try synth.finishCurrent(with: Self.buffer(frames: 8000))
        _ = try await task.value

        XCTAssertEqual(synth.texts, ["hello"])
    }

    func testProvidedLanguageIsPreparedOnceAndBypassesDetection() async throws {
        let synth = TestSpeechSynthesizer()
        let detector = RecordingSpeechLanguageDetector(result: "fr")
        let generator = SpeechAudioGenerator(
            synthesizerFactory: { synth },
            languageDetector: { sample in await detector.detect(sample) }
        )
        let task = Task { try await generate(generator, ["Ciao", "come stai"], languageTag: "it") }
        try await synth.waitForCallCount(1)
        try synth.finishCurrent(with: Self.buffer(frames: 8000))
        try await synth.waitForCallCount(2)
        try synth.finishCurrent(with: Self.buffer(frames: 8000))
        _ = try await task.value

        XCTAssertEqual(synth.preparedLanguages.count, 1)
        XCTAssertEqual(try XCTUnwrap(synth.preparedLanguages.first), "it")
        let detectedSamples = await detector.samples
        XCTAssertTrue(detectedSamples.isEmpty)
    }

    func testLanguageDetectionRunsOnceWhenNoHintIsProvided() async throws {
        let synth = TestSpeechSynthesizer()
        let detector = RecordingSpeechLanguageDetector(result: "it")
        let generator = SpeechAudioGenerator(
            synthesizerFactory: { synth },
            languageDetector: { sample in await detector.detect(sample) }
        )
        let task = Task { try await generate(generator, ["Buongiorno", "Benvenuti"]) }
        try await synth.waitForCallCount(1)
        try synth.finishCurrent(with: Self.buffer(frames: 8000))
        try await synth.waitForCallCount(2)
        try synth.finishCurrent(with: Self.buffer(frames: 8000))
        _ = try await task.value

        XCTAssertEqual(synth.preparedLanguages.count, 1)
        XCTAssertEqual(try XCTUnwrap(synth.preparedLanguages.first), "it")
        let detectedSamples = await detector.samples
        XCTAssertEqual(detectedSamples.count, 1)
        XCTAssertTrue(detectedSamples[0].contains("Buongiorno"))
    }

    func testMissingKnownVoiceFailsAndRemovesTemporaryOutput() async {
        let synth = TestSpeechSynthesizer()
        synth.preparationError = SpeechAudioGenerationError.voiceUnavailable
        let generator = SpeechAudioGenerator(
            synthesizerFactory: { synth },
            languageDetector: { _ in nil }
        )

        do {
            _ = try await generate(generator, ["hello"], languageTag: "it")
            XCTFail("Expected voice failure")
        } catch SpeechAudioGenerationError.voiceUnavailable {
            XCTAssertTrue(synth.texts.isEmpty)
            XCTAssertEqual(try files(in: XCTUnwrap(directories.last)), [])
        } catch {
            XCTFail("Unexpected error: \(error)")
        }
    }

    func testCancellationDuringVoiceAvailabilityCreatesNoSynthesizerOrAudioOutput() async throws {
        let gate = AsyncVoiceAvailabilityGate()
        let synth = TestSpeechSynthesizer()
        var synthesizerFactoryCalls = 0
        var writerFactoryCalls = 0
        let generator = SpeechAudioGenerator(
            synthesizerFactory: {
                synthesizerFactoryCalls += 1
                return synth
            },
            writerFactory: { _, _ in
                writerFactoryCalls += 1
                throw SpeechAudioGenerationError.synthesisFailed
            },
            voiceAvailable: { await gate.wait() }, languageDetector: noDetectedLanguage
        )
        defer { gate.resume(true) }

        let task = Task { try await generate(generator, ["cancelled"]) }
        try await waitUntilVoiceAvailabilityIsWaiting(gate)
        task.cancel()
        gate.resume(true)
        do {
            _ = try await task.value
            XCTFail("Expected cancellation")
        } catch is CancellationError {
            XCTAssertEqual(synthesizerFactoryCalls, 0)
            XCTAssertEqual(writerFactoryCalls, 0)
            XCTAssertTrue(synth.texts.isEmpty)
        }

        XCTAssertEqual(try files(in: XCTUnwrap(directories.last)), [])
    }

    func testLateVoiceAvailabilityFromOldGenerationCannotStopNewSynthesizer() async throws {
        let availability = FirstVoiceCallGate()
        let synth = TestSpeechSynthesizer()
        let generator = SpeechAudioGenerator(
            synthesizerFactory: { synth },
            voiceAvailable: { await availability.check() }, languageDetector: noDetectedLanguage
        )
        defer { availability.resumeFirstCall(true) }

        let oldTask = Task { try await generate(generator, ["old generation"]) }
        try await waitUntilVoiceAvailabilityIsWaiting(availability.gate)

        let newTask = Task { try await generate(generator, ["new generation"]) }
        try await synth.waitForCallCount(1)
        availability.resumeFirstCall(true)

        do {
            _ = try await oldTask.value
            XCTFail("Expected the superseded generation to be cancelled")
        } catch is CancellationError {
            XCTAssertEqual(synth.texts, ["new generation"])
            XCTAssertFalse(synth.stopped)
        }

        try synth.finishCurrent(with: Self.buffer(frames: 8000))
        _ = try await newTask.value
        XCTAssertEqual(synth.texts, ["new generation"])
        XCTAssertFalse(synth.stopped)
    }

    private func waitUntilVoiceAvailabilityIsWaiting(_ gate: AsyncVoiceAvailabilityGate) async throws {
        for _ in 0 ..< 10000 {
            if gate.isWaiting {
                return
            }
            await Task.yield()
        }
        throw SpeechAudioGenerationError.timedOut
    }

    func testStartupCleanupRemovesOwnedOrphansAndPreservesLaterOutput() throws {
        let temporary = FileManager.default.temporaryDirectory
        let orphan = temporary.appendingPathComponent("reader-speech-\(UUID().uuidString)", isDirectory: true)
        let unrelated = temporary.appendingPathComponent("unrelated-speech-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: orphan, withIntermediateDirectories: true)
        try FileManager.default.createDirectory(at: unrelated, withIntermediateDirectories: true)
        try Data("old output".utf8).write(to: orphan.appendingPathComponent("speech.caf"))
        defer {
            try? FileManager.default.removeItem(at: orphan)
            try? FileManager.default.removeItem(at: unrelated)
        }
        let generator = SpeechAudioGenerator(synthesizerFactory: { TestSpeechSynthesizer() })

        let first = try generator.createOutputDirectory()
        defer { try? FileManager.default.removeItem(at: first) }
        XCTAssertFalse(FileManager.default.fileExists(atPath: orphan.path))
        XCTAssertTrue(FileManager.default.fileExists(atPath: unrelated.path))

        let second = try generator.createOutputDirectory()
        defer { try? FileManager.default.removeItem(at: second) }
        XCTAssertTrue(FileManager.default.fileExists(atPath: first.path))
    }

    func testRetryWritesToItsOwnFileSoALateCleanupCannotDeleteIt() async throws {
        let synth = TestSpeechSynthesizer()
        let generator = SpeechAudioGenerator(synthesizerFactory: { synth }, languageDetector: noDetectedLanguage)
        let directory = try generator.createOutputDirectory()
        directories.append(directory)
        var urls: Set<URL> = []
        for attempt in 1 ... 2 {
            let task = Task { try await generator.generateSegments(request(["first"], in: directory)) { urls.insert($0.url) } }
            try await synth.waitForCallCount(attempt)
            try synth.finishCurrent(with: Self.buffer(frames: 8000))
            try await task.value
        }

        XCTAssertEqual(urls.count, 2)
    }

    private func generate(
        _ generator: SpeechAudioGenerator, _ texts: [String], languageTag: String? = nil
    ) async throws -> [SpeechAudioSegment] {
        let directory = try generator.createOutputDirectory()
        directories.append(directory)
        var segments: [SpeechAudioSegment] = []
        try await generator.generateSegments(request(texts, in: directory, languageTag: languageTag)) { segments.append($0) }
        return segments
    }

    private func request(
        _ texts: [String], in directory: URL, languageTag: String? = nil, firstIndex: Int = 0
    ) -> SpeechGenerationRequest {
        SpeechGenerationRequest(texts: texts, languageTag: languageTag, directory: directory, firstIndex: firstIndex)
    }

    private func files(in directory: URL) throws -> [String] {
        try FileManager.default.contentsOfDirectory(atPath: directory.path).sorted()
    }

    private static func buffer(frames: AVAudioFrameCount) throws -> AVAudioPCMBuffer {
        guard let format = AVAudioFormat(commonFormat: .pcmFormatFloat32, sampleRate: 16000, channels: 1, interleaved: false),
              let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: frames),
              let channel = buffer.floatChannelData?[0]
        else {
            throw SpeechAudioGenerationError.synthesisFailed
        }
        buffer.frameLength = frames
        channel.initialize(repeating: 0, count: Int(frames))
        return buffer
    }
}

private actor RecordingSpeechLanguageDetector {
    private let result: String?
    private(set) var samples: [String] = []

    init(result: String?) {
        self.result = result
    }

    func detect(_ sample: String) -> String? {
        samples.append(sample)
        return result
    }
}

import AVFoundation
import XCTest

@MainActor
final class NativeSpeechSynthesizerTests: XCTestCase {
    /// Uses the system voices: the end of an utterance is reported differently between iOS releases.
    func testEveryUtteranceReportsItsEndAfterDeliveringAudio() async throws {
        let synthesizer = NativeSpeechSynthesizer()
        try await synthesizer.prepare(languageTag: "en-US")

        for text in ["The first sentence.", "The second sentence."] {
            var frames: AVAudioFrameCount = 0
            let utterance = Task {
                try await synthesizer.synthesize(text) { frames += $0.frameLength }
            }
            let timeout = Task {
                try await Task.sleep(for: .seconds(30))
                utterance.cancel()
            }
            defer { timeout.cancel() }

            do {
                let finished = try await utterance.value
                XCTAssertTrue(finished)
                XCTAssertGreaterThan(frames, 0)
            } catch is CancellationError {
                XCTFail("The synthesizer never reported the end of \"\(text)\"")
                return
            }
        }
    }

    func testAnEmptyBufferInTheMiddleOfATextDoesNotCutOffTheRest() async throws {
        let synthesizer = NativeSpeechSynthesizer(synthesizer: PausingSpeechSynthesizer())
        var frames: AVAudioFrameCount = 0

        let finished = try await synthesizer.synthesize("A long text.") { frames += $0.frameLength }

        XCTAssertTrue(finished)
        XCTAssertEqual(frames, 2 * PausingSpeechSynthesizer.framesPerPart, "The audio after the empty buffer is missing")
    }
}

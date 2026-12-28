import AVFoundation
import Darwin
import Foundation

@MainActor
final class NativeSpeechSynthesizer: NSObject, SpeechSynthesizerDriving {
    private let synthesizer = AVSpeechSynthesizer()
    private var continuation: CheckedContinuation<Bool, Error>?
    private var receiveBuffer: (@MainActor (AVAudioPCMBuffer) throws -> Void)?
    private var activeUtteranceID: UUID?
    private var utterance = AVSpeechUtterance(string: "")
    private var finished = false
    private var selectedVoice: AVSpeechSynthesisVoice?

    override init() {
        super.init()
        synthesizer.delegate = self
    }

    func prepare(languageTag: String?) async throws {
        selectedVoice = nil
        guard let languageTag else { return }
        let voiceIdentifier = await Task.detached(priority: .userInitiated) { () -> String? in
            guard let requestedPrimaryLanguage = Self.primaryLanguage(for: languageTag),
                  let voice = AVSpeechSynthesisVoice(language: languageTag),
                  Self.primaryLanguage(for: voice.language) == requestedPrimaryLanguage
            else {
                return nil
            }
            return voice.identifier
        }.value
        try Task.checkCancellation()
        guard let voiceIdentifier,
              let voice = AVSpeechSynthesisVoice(identifier: voiceIdentifier),
              Self.primaryLanguage(for: voice.language) == Self.primaryLanguage(for: languageTag)
        else {
            throw SpeechAudioGenerationError.voiceUnavailable
        }
        selectedVoice = voice
    }

    private nonisolated static func primaryLanguage(for languageTag: String) -> String? {
        languageTag.split(whereSeparator: { $0 == "-" || $0 == "_" }).first.map { String($0).lowercased() }
    }

    func synthesize(_ text: String, receive: @escaping @MainActor (AVAudioPCMBuffer) throws -> Void) async throws -> Bool {
        let utteranceID = UUID()
        return try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { continuation in
                self.continuation = continuation
                receiveBuffer = receive
                activeUtteranceID = utteranceID
                finished = false
                utterance = AVSpeechUtterance(string: text)
                utterance.voice = selectedVoice
                synthesizer.write(utterance) { @Sendable [weak self] audioBuffer in
                    guard let pcmBuffer = audioBuffer as? AVAudioPCMBuffer else { return }
                    let isEnd = pcmBuffer.frameLength == 0
                    // Safe: a fresh copy that only the main-queue block below uses.
                    nonisolated(unsafe) let ownedBuffer: AVAudioPCMBuffer?
                    if isEnd {
                        ownedBuffer = nil
                    } else {
                        guard let copy = Self.copyBuffer(pcmBuffer) else { return }
                        ownedBuffer = copy
                    }
                    DispatchQueue.main.async { [weak self] in
                        guard let self, self.activeUtteranceID == utteranceID, !self.finished else { return }
                        if isEnd {
                            self.finishUtterance()
                        } else {
                            guard let ownedBuffer else { return }
                            do { try self.receiveBuffer?(ownedBuffer) } catch {
                                self.finished = true
                                self.synthesizer.stopSpeaking(at: .immediate)
                                self.continuation?.resume(throwing: error)
                                self.continuation = nil
                                self.receiveBuffer = nil
                            }
                        }
                    }
                }
            }
        } onCancel: {
            DispatchQueue.main.async { [weak self] in
                guard let self, self.activeUtteranceID == utteranceID else { return }
                self.stop()
            }
        }
    }

    private func finishUtterance() {
        finished = true
        receiveBuffer = nil
        continuation?.resume(returning: true)
        continuation = nil
    }

    func stop() {
        finished = true
        activeUtteranceID = nil
        synthesizer.stopSpeaking(at: .immediate)
        continuation?.resume(throwing: CancellationError())
        continuation = nil
        receiveBuffer = nil
    }

    private nonisolated static func copyBuffer(_ source: AVAudioPCMBuffer) -> AVAudioPCMBuffer? {
        guard let copy = AVAudioPCMBuffer(pcmFormat: source.format, frameCapacity: source.frameLength) else {
            return nil
        }
        copy.frameLength = source.frameLength
        let sourceList = UnsafeMutablePointer(mutating: source.audioBufferList)
        let sourceBuffers = UnsafeMutableAudioBufferListPointer(sourceList)
        let destinationBuffers = UnsafeMutableAudioBufferListPointer(copy.mutableAudioBufferList)
        guard sourceBuffers.count == destinationBuffers.count else { return nil }
        for index in sourceBuffers.indices {
            guard let sourceData = sourceBuffers[index].mData,
                  let destinationData = destinationBuffers[index].mData,
                  destinationBuffers[index].mDataByteSize >= sourceBuffers[index].mDataByteSize else { return nil }
            memcpy(destinationData, sourceData, Int(sourceBuffers[index].mDataByteSize))
        }
        return copy
    }
}

extension NativeSpeechSynthesizer: AVSpeechSynthesizerDelegate {
    /// Some releases, iOS 27.3 among them, never end `write` with an empty buffer.
    nonisolated func speechSynthesizer(_: AVSpeechSynthesizer, didFinish utterance: AVSpeechUtterance) {
        let finishedUtterance = ObjectIdentifier(utterance)
        // Queued like the buffers, so it can't overtake the last one.
        DispatchQueue.main.async { [weak self] in
            guard let self, ObjectIdentifier(self.utterance) == finishedUtterance, !finished else { return }
            finishUtterance()
        }
    }
}

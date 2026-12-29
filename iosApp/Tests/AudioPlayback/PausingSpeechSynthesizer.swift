import AVFoundation

/// Behaves like iOS 27.2, which sends an empty buffer between two parts of a long text and again at its end.
final class PausingSpeechSynthesizer: AVSpeechSynthesizer {
    static let framesPerPart: AVAudioFrameCount = 8000

    override func write(_ utterance: AVSpeechUtterance, toBufferCallback bufferCallback: @escaping AVSpeechSynthesizer.BufferCallback) {
        guard let format = AVAudioFormat(standardFormatWithSampleRate: 16000, channels: 1) else { return }
        for frames in [Self.framesPerPart, 0, Self.framesPerPart, 0] {
            guard let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: Self.framesPerPart) else { return }
            buffer.frameLength = frames
            bufferCallback(buffer)
        }
        delegate?.speechSynthesizer?(self, didFinish: utterance)
    }
}

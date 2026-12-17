import Foundation

enum SpeechAudioGenerationError: Error {
    case voiceUnavailable
    case outputTooLarge
    case timedOut
    case synthesisFailed
}

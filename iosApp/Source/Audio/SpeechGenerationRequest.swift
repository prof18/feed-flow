import Foundation

struct SpeechGenerationRequest {
    let texts: [String]
    let languageTag: String?
    let directory: URL
    /// The first text to synthesise. Retry skips the texts that already have audio.
    let firstIndex: Int
}

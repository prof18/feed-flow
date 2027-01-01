import FeedFlowKit
import SwiftUI

extension AudioPlaybackController {
    /// Needs Koin: don't read it before `startKoin`.
    static let shared = AudioPlaybackController(
        positionStore: RepositoryAudioPlaybackPositionStore(
            repository: Deps.shared.getAudioPlaybackPositionRepository()
        ),
        speechText: { title, content in
            try await Deps.shared.getReaderSpeechText().segments(title: title, content: content)
        }
    )
}

@MainActor
extension EnvironmentValues {
    var audioPlaybackController: AudioPlaybackController {
        if let controller = self[AudioPlaybackController.self] {
            return controller
        }
        reportMissingEnvironmentObject("AudioPlaybackController")
        return .shared
    }
}

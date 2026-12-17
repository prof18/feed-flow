import SwiftUI

/// Stands where the play button appears once the first speech segment is ready.
struct SpeechPreparationIndicator: View {
    var body: some View {
        ProgressView()
            .frame(width: 44, height: 44)
            .accessibilityLabel(feedFlowStrings.readerModeTtsPreparing)
            .accessibilityIdentifier(AudioPlayerAccessibilityIdentifiers.preparing)
    }
}

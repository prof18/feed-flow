import SwiftUI

/// Reads `AppState` the way the app's views do.
struct AppStateKeyPathReader: View {
    @Environment(\.appState)
    private var appState

    let onRead: (AppState) -> Void

    var body: some View {
        onRead(appState)
        return Color.clear
    }
}

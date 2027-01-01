import SwiftUI

/// Reports the `AppState` it finds in the environment: nil, rather than a crash, when there is none.
struct AppStateReader: View {
    @Environment(AppState.self)
    private var appState: AppState?

    let onRead: (AppState?) -> Void

    var body: some View {
        onRead(appState)
        return Color.clear
    }
}

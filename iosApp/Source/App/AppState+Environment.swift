import SwiftUI

@MainActor
extension AppState {
    /// One instance for every read. Each window has its own `AppState`, so this is never the real one.
    static let missing = AppState()
}

@MainActor
extension EnvironmentValues {
    var appState: AppState {
        if let appState = self[AppState.self] {
            return appState
        }
        reportMissingEnvironmentObject("AppState")
        return .missing
    }
}

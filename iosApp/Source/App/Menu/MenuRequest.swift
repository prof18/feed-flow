import SwiftUI

/// The id makes choosing the same command twice two different requests.
struct MenuRequest: Equatable {
    let id = UUID()
    let action: MenuAction
}

extension View {
    /// Runs when a menu command is about to show its own screen, so this view can close what would cover it.
    func onScreenMenuRequest(of appState: AppState, perform action: @escaping () -> Void) -> some View {
        onChange(of: appState.menuRequest) { _, request in
            if request?.action.opensScreen == true {
                action()
            }
        }
    }
}

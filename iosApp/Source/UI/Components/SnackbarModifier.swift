import SwiftUI

struct SnackbarPresentationSurfaceModifier: ViewModifier {
    @Environment(\.snackbarSurfaceDepth)
    private var parentDepth
    @State private var surface = UUID()

    let appState: AppState

    func body(content: Content) -> some View {
        content
            .environment(\.snackbarSurfaceDepth, parentDepth + 1)
            .overlay(alignment: .bottom) {
                SnackbarOverlay(surface: surface)
            }
            .environment(appState)
            .onAppear {
                appState.snackbarPresentation.register(surface, depth: parentDepth + 1)
            }
            .onDisappear {
                appState.snackbarPresentation.unregister(surface)
            }
    }
}

extension View {
    /// Takes `appState` instead of reading it from the environment: in the background, iOS can update a sheet
    /// without the environment of the view that presented it. The sheet's content gets it from here.
    func snackbarPresentationSurface(in appState: AppState) -> some View {
        modifier(SnackbarPresentationSurfaceModifier(appState: appState))
    }
}

private extension EnvironmentValues {
    @Entry var snackbarSurfaceDepth = 0
}

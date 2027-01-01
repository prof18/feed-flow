import SwiftUI

/// Shows the tapped article image full screen and closes it when another screen is about to open.
struct ReaderImageViewerPresenter: ViewModifier {
    @Environment(AppState.self)
    private var appState

    @Binding var imageUrl: URL?

    func body(content: Content) -> some View {
        content
            .onChange(of: appState.addFeedLinkRevision) {
                imageUrl = nil
            }
            .onScreenMenuRequest(of: appState) {
                imageUrl = nil
            }
            .fullScreenCover(
                isPresented: Binding(
                    get: { imageUrl != nil },
                    set: {
                        if !$0 {
                            imageUrl = nil
                        }
                    }
                )
            ) {
                Group {
                    if let imageUrl {
                        ReaderImageViewer(
                            imageUrl: imageUrl,
                            onClose: { self.imageUrl = nil }
                        )
                    }
                }
                .snackbarPresentationSurface(in: appState)
            }
    }
}

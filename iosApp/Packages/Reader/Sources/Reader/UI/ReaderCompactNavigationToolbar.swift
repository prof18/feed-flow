import SwiftUI

/// The bottom bar of the reader before iOS 26, where the system toolbar carries no bottom items.
struct ReaderCompactNavigationToolbar: View {
    let actions: ReaderViewActions
    let toolbarUrl: URL?
    let isFetching: Bool
    let openInBrowser: (URL) -> Void

    var body: some View {
        HStack(spacing: 0) {
            // Open in browser - left edge
            if actions.hasUrl, let url = toolbarUrl {
                Button {
                    openInBrowser(url)
                } label: {
                    Image(systemName: "globe")
                        .font(.title3)
                        .foregroundStyle(.primary)
                        .frame(width: 50, height: 44)
                }
                .background(.regularMaterial)
                .clipShape(Capsule())
                .shadow(radius: 8)
                .disabled(isFetching)
                .accessibilityLabel(actions.strings.openInBrowser)
                .accessibilityIdentifier(ReaderAccessibilityIdentifiers.browserButton)
            }

            Spacer()

            // Navigation arrows - right edge
            HStack(spacing: 0) {
                Button {
                    actions.onNavigateToPrevious?()
                } label: {
                    Image(systemName: "chevron.left")
                        .font(.title3)
                        .foregroundStyle(.primary)
                        .frame(width: 50, height: 44)
                }
                .disabled(actions.onNavigateToPrevious == nil)
                .accessibilityLabel(actions.strings.previousArticle)
                .accessibilityIdentifier(ReaderAccessibilityIdentifiers.previousButton)

                Button {
                    actions.onNavigateToNext?()
                } label: {
                    Image(systemName: "chevron.right")
                        .font(.title3)
                        .foregroundStyle(.primary)
                        .frame(width: 50, height: 44)
                }
                .disabled(actions.onNavigateToNext == nil)
                .accessibilityLabel(actions.strings.nextArticle)
                .accessibilityIdentifier(ReaderAccessibilityIdentifiers.nextButton)
            }
            .background(.regularMaterial)
            .clipShape(Capsule())
            .shadow(radius: 8)
        }
        .padding(.horizontal, 16)
        .padding(.bottom, 16)
    }
}

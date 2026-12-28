import SwiftUI

struct ReaderIOS26Toolbar<TextSettings: View>: ToolbarContent {
    let actions: ReaderViewActions
    let readerStatus: ReaderStatus
    let isBookmarked: Bool
    let toolbarUrl: URL?
    let isFetching: Bool
    let openInBrowser: (URL) -> Void
    let showFontSizeMenu: Binding<Bool>
    let textSettings: () -> TextSettings

    @ToolbarContentBuilder var body: some ToolbarContent {
        // Bottom bar - left edge
        if actions.hasUrl, let url = toolbarUrl {
            ToolbarItem(placement: .bottomBar) {
                Button {
                    openInBrowser(url)
                } label: {
                    Label(actions.strings.openInBrowser, systemImage: "globe")
                }
                .disabled(isFetching)
                .accessibilityIdentifier(ReaderAccessibilityIdentifiers.browserButton)
            }
        }

        // Bottom bar - right edge (navigation arrows)
        if #available(iOS 26.0, *) {
            ToolbarSpacer(.flexible, placement: .bottomBar)
        }

        ToolbarItemGroup(placement: .bottomBar) {
            Button {
                actions.onNavigateToPrevious?()
            } label: {
                Label(actions.strings.previousArticle, systemImage: "chevron.left")
            }
            .disabled(actions.onNavigateToPrevious == nil)
            .accessibilityIdentifier(ReaderAccessibilityIdentifiers.previousButton)

            Button {
                actions.onNavigateToNext?()
            } label: {
                Label(actions.strings.nextArticle, systemImage: "chevron.right")
            }
            .disabled(actions.onNavigateToNext == nil)
            .accessibilityIdentifier(ReaderAccessibilityIdentifiers.nextButton)
        }

        // Top bar: Share button
        if actions.hasUrl, let url = toolbarUrl {
            if #available(iOS 26.0, *) {
                ToolbarSpacer(.fixed)
            }

            ToolbarItem(placement: .navigationBarTrailing) {
                ShareLink(
                    item: url,
                    label: {
                        Label(actions.strings.share, systemImage: "square.and.arrow.up")
                    }
                )
                .disabled(isFetching)
            }

            if #available(iOS 26.0, *) {
                ToolbarSpacer(.fixed)
            }
        }

        // Top bar: Menu with other actions
        ToolbarItem(placement: .primaryAction) {
            Menu {
                ReaderMoreMenuItems(actions: actions, readerStatus: readerStatus, isBookmarked: isBookmarked)
            } label: {
                Label(actions.strings.moreOptions, systemImage: "ellipsis.circle")
                    .accessibilityIdentifier(ReaderAccessibilityIdentifiers.moreMenuButton)
            }
            .popover(isPresented: showFontSizeMenu, arrowEdge: .top) {
                textSettings()
            }
        }
    }
}

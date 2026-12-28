import SwiftUI

struct ReaderLegacyToolbar<TextSettings: View>: ToolbarContent {
    let actions: ReaderViewActions
    let readerStatus: ReaderStatus
    let isBookmarked: Bool
    let toolbarUrl: URL?
    let isFetching: Bool
    let showFontSizeMenu: Binding<Bool>
    let textSettings: () -> TextSettings

    @ToolbarContentBuilder var body: some ToolbarContent {
        // Share button
        if actions.hasUrl, let url = toolbarUrl {
            ToolbarItem(placement: .navigationBarTrailing) {
                ShareLink(
                    item: url,
                    label: {
                        Label(actions.strings.share, systemImage: "square.and.arrow.up")
                    }
                )
                .disabled(isFetching)
            }
        }

        // Menu with other actions
        ToolbarItem(placement: .primaryAction) {
            Menu {
                ReaderMoreMenuItems(actions: actions, readerStatus: readerStatus, isBookmarked: isBookmarked)
            } label: {
                Image(systemName: "ellipsis.circle")
                    .accessibilityLabel(actions.strings.moreOptions)
                    .accessibilityIdentifier(ReaderAccessibilityIdentifiers.moreMenuButton)
            }
            .popover(isPresented: showFontSizeMenu, arrowEdge: .top) {
                textSettings()
            }
        }
    }
}

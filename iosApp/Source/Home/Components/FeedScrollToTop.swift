import SwiftUI

/// Observe the scroll threshold here so showing the button doesn't invalidate the feed list.
struct FeedScrollToTop: ViewModifier {
    @Environment(HomeListIndexHolder.self)
    private var indexHolder

    let hasArticles: Bool
    let showsLoadingHeader: Bool
    @Binding var keepsLoadingHeaderSpace: Bool
    let onScrollToTop: () -> Void

    func body(content: Content) -> some View {
        let isAwayFromTop = indexHolder.isAwayFromTop
        content
            .showsScrollToTop(isVisible: hasArticles && isAwayFromTop, onScrollToTop: onScrollToTop)
            // Removing the header while scrolled away would shift the list. Keep its space until the top.
            .onChange(of: showsLoadingHeader && isAwayFromTop) { _, isLoadingAwayFromTop in
                if isLoadingAwayFromTop {
                    keepsLoadingHeaderSpace = true
                }
            }
            .onChange(of: isAwayFromTop) { _, isAway in
                if !isAway {
                    keepsLoadingHeaderSpace = false
                }
            }
    }
}

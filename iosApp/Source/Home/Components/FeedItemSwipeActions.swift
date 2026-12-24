import FeedFlowKit
import Foundation
import SwiftUI

/// Swipe actions on a feed item row, with accessibility actions for the toggles no swipe covers.
struct FeedItemSwipeActions: ViewModifier {
    @Environment(\.openURL)
    private var openURL
    @Environment(BrowserSelector.self)
    private var browserSelector
    @Environment(AppState.self)
    private var appState

    let feedItem: FeedItem
    let swipeActions: SwipeActions
    var allowsSwipeActions = true
    let onBookmarkClick: (FeedItemId, Bool) -> Void
    let onReadStatusClick: (FeedItemId, Bool) -> Void

    func body(content: Content) -> some View {
        content
            .accessibilityActions {
                if !hasSwipeAction(.toggleReadStatus) {
                    Button(feedItem.isRead ? feedFlowStrings.menuMarkAsUnread : feedFlowStrings.menuMarkAsRead) {
                        onReadStatusClick(FeedItemId(id: feedItem.id), !feedItem.isRead)
                    }
                }
                if !hasSwipeAction(.toggleBookmarkStatus) {
                    Button(
                        feedItem.isBookmarked
                            ? feedFlowStrings.menuRemoveFromBookmark
                            : feedFlowStrings.menuAddToBookmark
                    ) {
                        onBookmarkClick(FeedItemId(id: feedItem.id), !feedItem.isBookmarked)
                    }
                }
            }
            .swipeActions(edge: .trailing) {
                if allowsSwipeActions && swipeActions.leftSwipeAction != .none {
                    swipeActionButton(for: swipeActions.leftSwipeAction)
                }
            }
            .swipeActions(edge: .leading) {
                if allowsSwipeActions && swipeActions.rightSwipeAction != .none {
                    swipeActionButton(for: swipeActions.rightSwipeAction)
                }
            }
    }

    private func hasSwipeAction(_ type: SwipeActionType) -> Bool {
        allowsSwipeActions &&
            (swipeActions.leftSwipeAction == type || swipeActions.rightSwipeAction == type)
    }

    @ViewBuilder
    private func swipeActionButton(for action: SwipeActionType) -> some View {
        switch action {
        case .toggleReadStatus:
            createSwipeButton(
                action: { onReadStatusClick(FeedItemId(id: feedItem.id), !feedItem.isRead) },
                isToggled: feedItem.isRead,
                toggledImageName: "envelope.badge",
                untoggledImageName: "envelope.open",
                accessibilityLabel: feedItem.isRead ? feedFlowStrings.menuMarkAsUnread : feedFlowStrings.menuMarkAsRead
            )
        case .toggleBookmarkStatus:
            createSwipeButton(
                action: { onBookmarkClick(FeedItemId(id: feedItem.id), !feedItem.isBookmarked) },
                isToggled: feedItem.isBookmarked,
                toggledImageName: "bookmark.slash",
                untoggledImageName: "bookmark",
                accessibilityLabel: feedItem.isBookmarked
                    ? feedFlowStrings.menuRemoveFromBookmark
                    : feedFlowStrings.menuAddToBookmark
            )
        case .openInBrowser:
            // URL-less items have nothing to open in a browser.
            if feedItem.url.isEmpty {
                EmptyView()
            } else {
                Button(action: openItemInBrowser) {
                    Image(systemName: "globe")
                }
                .accessibilityLabel(feedFlowStrings.readerModeFallbackOpenBrowserButton)
            }
        case .none:
            EmptyView()
        @unknown default:
            EmptyView()
        }
    }

    private func createSwipeButton(
        action: @escaping () -> Void,
        isToggled: Bool,
        toggledImageName: String,
        untoggledImageName: String,
        accessibilityLabel: String
    ) -> some View {
        Button(action: action) {
            Image(systemName: isToggled ? toggledImageName : untoggledImageName)
        }
        .accessibilityLabel(accessibilityLabel)
    }

    private func openItemInBrowser() {
        guard let url = URL(string: feedItem.url) else {
            return
        }

        let mode = BrowserResolver.shared.browserActionMode(
            feedMode: feedItem.feedSource.articleOpenMode,
            globalMode: browserSelector.articleOpenMode()
        )
        if browserSelector.opensArticleInApp(for: mode), browserSelector.isValidForInAppBrowser(url) {
            appState.openInAppBrowser(url: url)
        } else {
            openURL(browserSelector.getUrlForArticleBrowser(stringUrl: feedItem.url))
        }

        if !feedItem.isRead {
            onReadStatusClick(FeedItemId(id: feedItem.id), true)
        }
    }
}

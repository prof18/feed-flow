import FeedFlowKit
import Foundation
import SwiftUI

struct FeedItemRowView: View {
    @Environment(\.openURL)
    private var openURL
    @Environment(BrowserSelector.self)
    private var browserSelector
    @Environment(AppState.self)
    private var appState

    let feedItem: FeedItem
    let index: Int
    let feedFontSizes: FeedFontSizes
    let swipeActions: SwipeActions
    let feedLayout: FeedLayout
    var isGridCell = false
    let currentFeedFilter: FeedFilter
    var allowsSwipeActions = true
    var feedItemDisplaySettings = FeedItemDisplaySettings(
        isHideUnreadDotEnabled: false,
        isHideFeedSourceEnabled: false,
        descriptionLineLimit: .three
    )
    let onItemClick: (FeedItemUrlInfo) -> Void
    let onReaderModeClick: (FeedItemUrlInfo) -> Void
    let onBookmarkClick: (FeedItemId, Bool) -> Void
    let onReadStatusClick: (FeedItemId, Bool) -> Void

    var body: some View {
        Button(
            action: {
                opener.open(feedItem)
            },
            label: {
                FeedItemView(
                    feedItem: feedItem,
                    index: index,
                    feedFontSizes: feedFontSizes,
                    feedLayout: feedLayout,
                    isGridCell: isGridCell,
                    currentFeedFilter: currentFeedFilter,
                    feedItemDisplaySettings: feedItemDisplaySettings
                )
                .contentShape(Rectangle())
            }
        )
        .buttonStyle(.plain)
        .accessibilityIdentifier(FeedItemAccessibilityIdentifiers.row(feedItem.id))
        .accessibilityValue(feedItem.accessibilityState(strings: feedFlowStrings) ?? "")
        .id(feedItem.id)
        .listRowInsets(EdgeInsets())
        .hoverEffect()
        .modifier(
            FeedItemSwipeActions(
                feedItem: feedItem,
                swipeActions: swipeActions,
                allowsSwipeActions: allowsSwipeActions,
                onBookmarkClick: onBookmarkClick,
                onReadStatusClick: onReadStatusClick
            )
        )
    }

    private var opener: FeedItemOpener {
        FeedItemOpener(
            openURL: openURL,
            browserSelector: browserSelector,
            appState: appState,
            onItemClick: onItemClick,
            onReaderModeClick: onReaderModeClick
        )
    }
}

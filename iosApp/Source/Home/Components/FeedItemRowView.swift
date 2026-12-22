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
        let urlInfo = FeedItemUrlInfo(
          id: feedItem.id,
          url: feedItem.url,
          title: feedItem.title,
          openOnlyOnBrowser: false,
          isBookmarked: feedItem.isBookmarked,
          articleOpenMode: feedItem.feedSource.articleOpenMode,
          commentsUrl: feedItem.commentsUrl,
          imageUrl: feedItem.imageUrl,
          feedSourceTitle: feedItem.feedSource.title,
          feedSourceBaseUrl: feedItem.feedSource.websiteUrlFallback(),
          author: feedItem.author
        )

        // URL-less items can only be shown in the reader from their feed content.
        if feedItem.url.isEmpty {
          onReaderModeClick(urlInfo)
          return
        }

        guard let url = URL(string: feedItem.url) else {
          onItemClick(urlInfo)
          return
        }

        switch browserSelector.resolvedOpenMode(for: urlInfo) {
        case .fullArticle, .feedContent:
          openReaderMode(urlInfo)
        case .internalBrowser:
          onItemClick(urlInfo)
          if browserSelector.isValidForInAppBrowser(url) {
            self.appState.openInAppBrowser(url: url)
          } else {
            openURL(browserSelector.getUrlForArticleBrowser(stringUrl: feedItem.url))
          }
        default:
          onItemClick(urlInfo)
          if browserSelector.opensArticleInApp(for: .preferredBrowser),
             browserSelector.isValidForInAppBrowser(url) {
            self.appState.openInAppBrowser(url: url)
          } else {
            openURL(browserSelector.getUrlForArticleBrowser(stringUrl: feedItem.url))
          }
        }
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

  private func openReaderMode(_ urlInfo: FeedItemUrlInfo) {
    if urlInfo.url.isEmpty || browserSelector.isReaderModeEligible(link: urlInfo.url) {
      onReaderModeClick(urlInfo)
    } else if let url = URL(string: urlInfo.url),
              browserSelector.opensArticleInApp(for: .preferredBrowser),
              browserSelector.isValidForInAppBrowser(url) {
      appState.openInAppBrowser(url: url)
    } else {
      openURL(browserSelector.getUrlForArticleBrowser(stringUrl: urlInfo.url))
    }
  }
}

import FeedFlowKit
import SwiftUI

/// Opens an article the way its feed and the settings ask for, from a tap on its row or from the keyboard.
@MainActor
struct FeedItemOpener {
    let openURL: OpenURLAction
    let browserSelector: BrowserSelector
    let appState: AppState
    let onItemClick: (FeedItemUrlInfo) -> Void
    let onReaderModeClick: (FeedItemUrlInfo) -> Void

    func open(_ feedItem: FeedItem) {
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
            feedSourceBaseUrl: feedItem.feedSource.websiteUrlFallback()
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
                appState.openInAppBrowser(url: url)
            } else {
                openURL(browserSelector.getUrlForArticleBrowser(stringUrl: feedItem.url))
            }
        default:
            onItemClick(urlInfo)
            if browserSelector.opensArticleInApp(for: .preferredBrowser),
               browserSelector.isValidForInAppBrowser(url) {
                appState.openInAppBrowser(url: url)
            } else {
                openURL(browserSelector.getUrlForArticleBrowser(stringUrl: feedItem.url))
            }
        }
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

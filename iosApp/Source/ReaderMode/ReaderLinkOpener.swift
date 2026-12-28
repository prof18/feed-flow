import FeedFlowKit
import SwiftUI

/// Opens the URLs the reader hands out, in the in-app browser or the browser the user chose.
@MainActor
struct ReaderLinkOpener {
    let browserSelector: BrowserSelector
    let appState: AppState
    let openURL: OpenURLAction
    let onInAppBrowserClick: ((URL) -> Void)?

    /// A link tapped inside the article.
    func openLink(_ url: URL) {
        if browserSelector.openInAppBrowser() {
            if let browserClick = onInAppBrowserClick {
                browserClick(url)
            } else {
                appState.openInAppBrowser(url: url)
            }
        } else {
            openURL(
                browserSelector.getUrlForDefaultBrowser(
                    stringUrl: url.absoluteString
                )
            )
        }
    }

    func openArchive(of articleUrl: URL) {
        let archiveUrlString = getArchiveISUrl(articleUrl: articleUrl.absoluteString)
        if let archiveUrl = URL(string: archiveUrlString) {
            openPage(archiveUrl)
        }
    }

    /// A page reached from the reader's toolbar, such as the comments or the archived copy.
    func openPage(_ url: URL) {
        if browserSelector.openInAppBrowser() {
            if let browserClick = onInAppBrowserClick {
                browserClick(url)
            } else {
                appState.navigate(
                    route: CommonViewRoute.inAppBrowser(url: url)
                )
            }
        } else {
            openURL(
                browserSelector.getUrlForDefaultBrowser(
                    stringUrl: url.absoluteString
                )
            )
        }
    }

    func openArticle(_ url: URL) {
        if browserSelector.opensArticleInApp(for: .preferredBrowser) {
            if let browserClick = onInAppBrowserClick {
                browserClick(url)
            } else {
                appState.openInAppBrowser(url: url)
            }
        } else {
            openURL(browserSelector.getUrlForArticleBrowser(stringUrl: url.absoluteString))
        }
    }

    /// Opens an article that `mode` sends to a browser. Returns false when its URL can't be parsed.
    func openArticle(of info: FeedItemUrlInfo, mode: ArticleOpenMode) -> Bool {
        guard let url = URL(string: info.url) else {
            return false
        }
        if browserSelector.opensArticleInApp(for: mode),
           browserSelector.isValidForInAppBrowser(url) {
            if let onInAppBrowserClick {
                onInAppBrowserClick(url)
            } else {
                appState.openInAppBrowser(url: url)
            }
        } else {
            openURL(browserSelector.getUrlForArticleBrowser(stringUrl: info.url))
        }
        return true
    }
}

import FeedFlowKit
import Foundation
import SwiftUI

struct FeedItemContextMenu: View {
    @Environment(\.openURL)
    private var openURL
    @Environment(BrowserSelector.self)
    private var browserSelector
    @Environment(AppState.self)
    private var appState

    let feedItem: FeedItem
    let onBookmarkClick: (FeedItemId, Bool) -> Void
    let onReadStatusClick: (FeedItemId, Bool) -> Void
    let onMarkAllAboveAsRead: (String) -> Void
    let onMarkAllBelowAsRead: (String) -> Void
    let onOpenFeedSettings: (FeedSource) -> Void

    var body: some View {
        makeReadUnreadButton(feedItem: feedItem)

        makeBookmarkButton(feedItem: feedItem)

        // URL-less items have no link to share
        if let shareableUrl = ShareableURL.make(from: feedItem.url) {
            makeShareButton(url: shareableUrl, title: feedItem.title)
        }

        Divider()

        if let commentUrl = feedItem.commentsUrl {
            makeCommentsButton(feedItem: feedItem)

            if let shareableCommentsUrl = ShareableURL.make(from: commentUrl) {
                makeShareCommentsButton(commentsUrl: shareableCommentsUrl)
            }

            Divider()
        }

        makeMarkAllAboveAsReadButton(feedItem: feedItem)

        makeMarkAllBelowAsReadButton(feedItem: feedItem)

        Divider()

        makeFeedSettingsButton(feedItem: feedItem)

        if let websiteUrl = feedItem.feedSource.websiteUrlFallback() {
            makeOpenWebsiteButton(websiteUrl: websiteUrl)
        }
    }

    @ViewBuilder
    private func makeReadUnreadButton(feedItem: FeedItem) -> some View {
        Button {
            onReadStatusClick(FeedItemId(id: feedItem.id), !feedItem.isRead)
        } label: {
            if feedItem.isRead {
                Label(feedFlowStrings.menuMarkAsUnread, systemImage: "envelope.badge")
            } else {
                Label(feedFlowStrings.menuMarkAsRead, systemImage: "envelope.open")
            }
        }
    }

    @ViewBuilder
    private func makeMarkAllAboveAsReadButton(feedItem: FeedItem) -> some View {
        Button {
            onMarkAllAboveAsRead(feedItem.id)
        } label: {
            Label(feedFlowStrings.menuMarkAllAboveAsRead, systemImage: "chevron.up.2")
        }
    }

    @ViewBuilder
    private func makeMarkAllBelowAsReadButton(feedItem: FeedItem) -> some View {
        Button {
            onMarkAllBelowAsRead(feedItem.id)
        } label: {
            Label(feedFlowStrings.menuMarkAllBelowAsRead, systemImage: "chevron.down.2")
        }
    }

    @ViewBuilder
    private func makeBookmarkButton(feedItem: FeedItem) -> some View {
        Button {
            onBookmarkClick(FeedItemId(id: feedItem.id), !feedItem.isBookmarked)
        } label: {
            if feedItem.isBookmarked {
                Label(feedFlowStrings.menuRemoveFromBookmark, systemImage: "bookmark.slash")
            } else {
                Label(feedFlowStrings.menuAddToBookmark, systemImage: "bookmark")
            }
        }
    }

    @ViewBuilder
    private func makeCommentsButton(feedItem: FeedItem) -> some View {
        if let commentsUrl = feedItem.commentsUrl {
            Button {
                if let url = URL(string: commentsUrl), browserSelector.openInAppBrowser() {
                    if browserSelector.isValidForInAppBrowser(url) {
                        appState.openInAppBrowser(url: url)
                    } else {
                        openURL(browserSelector.getUrlForDefaultBrowser(stringUrl: commentsUrl))
                    }
                } else {
                    openURL(browserSelector.getUrlForDefaultBrowser(stringUrl: commentsUrl))
                }
            } label: {
                Label(feedFlowStrings.menuOpenComments, systemImage: "bubble.left.and.bubble.right")
            }
        }
    }

    @ViewBuilder
    private func makeShareButton(url: URL, title: String?) -> some View {
        ShareLink(
            item: url,
            message: Text(title ?? "")
        ) {
            Label(feedFlowStrings.menuShare, systemImage: "square.and.arrow.up")
        }
    }

    @ViewBuilder
    private func makeShareCommentsButton(commentsUrl: URL) -> some View {
        ShareLink(item: commentsUrl) {
            Label(feedFlowStrings.menuShareComments, systemImage: "square.and.arrow.up.on.square")
        }
    }

    @ViewBuilder
    private func makeFeedSettingsButton(feedItem: FeedItem) -> some View {
        Button {
            onOpenFeedSettings(feedItem.feedSource)
        } label: {
            Label(feedFlowStrings.openFeedSettings, systemImage: "gearshape")
        }
    }

    @ViewBuilder
    private func makeOpenWebsiteButton(websiteUrl: String) -> some View {
        Button {
            openWebsite(websiteUrl)
        } label: {
            Label(feedFlowStrings.openFeedWebsiteButton, systemImage: "globe")
        }
    }

    private func openWebsite(_ url: String) {
        if let url = URL(string: url), browserSelector.openInAppBrowser() {
            if browserSelector.isValidForInAppBrowser(url) {
                appState.openInAppBrowser(url: url)
            } else {
                openURL(browserSelector.getUrlForDefaultBrowser(stringUrl: url.absoluteString))
            }
        } else {
            openURL(browserSelector.getUrlForDefaultBrowser(stringUrl: url))
        }
    }
}

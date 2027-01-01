import FeedFlowKit

enum MenuAction: Equatable {
    case refresh
    case markAllRead
    case deleteOldArticles
    case settings
    case search
    case addFeed
    case feedSettings
    case importExport
    case backupAccount(SyncAccounts)

    case previousArticle
    case nextArticle
    case toggleBookmark
    case toggleRead
    case openInBrowser
    case copyLink

    /// The action shows something of its own, so the open sheets have to close first.
    var opensScreen: Bool {
        switch self {
        case .markAllRead, .deleteOldArticles, .settings, .search, .addFeed, .feedSettings, .importExport,
             .backupAccount:
            true
        case .refresh, .previousArticle, .nextArticle, .toggleBookmark, .toggleRead, .openInBrowser, .copyLink:
            false
        }
    }
}

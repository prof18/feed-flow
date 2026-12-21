enum MenuAction {
    case refresh
    case markAllRead
    case deleteOldArticles
    case settings
    case addFeed
    case feedSettings
    case importExport

    /// The action shows something of its own, so the open sheets have to close first.
    var opensScreen: Bool {
        self != .refresh
    }
}

import FeedFlowKit
import SwiftUI

/// The keyboard and menu bar commands. They act on the `AppState` of the active window.
struct FeedFlowCommands: Commands {
    @FocusedValue(AppState.self)
    private var appState

    var body: some Commands {
        CommandGroup(replacing: .appSettings) {
            button(feedFlowStrings.settingsButton, .settings)
                .keyboardShortcut(",")
        }

        CommandGroup(replacing: .newItem) {
            button(feedFlowStrings.refreshFeeds, .refresh)
                .keyboardShortcut("r")

            Divider()

            button(feedFlowStrings.markAllReadButton, .markAllRead)
                .keyboardShortcut("a", modifiers: [.command, .shift])

            button(feedFlowStrings.clearOldArticlesButton, .deleteOldArticles)
        }

        SidebarCommands()

        CommandGroup(before: .sidebar) {
            button(feedFlowStrings.searchButtonContentDescription, .search)
                .keyboardShortcut("f")
        }

        CommandMenu(feedFlowStrings.menuArticle) {
            articleItems
        }

        CommandMenu(feedFlowStrings.feedsTitle) {
            button(feedFlowStrings.addFeed, .addFeed)
                .keyboardShortcut("n")

            button(
                feedFlowStrings.openFeedSettings,
                .feedSettings,
                isAvailable: appState?.selectedFeedSource != nil
            )
            .keyboardShortcut("e")

            Divider()

            button(feedFlowStrings.importExportLabel, .importExport)
        }
    }

    /// The open article, unless a sheet or the image viewer covers it.
    private var article: ArticleMenuState? {
        appState?.snackbarPresentation.frontmostSurface == nil ? appState?.articleMenu : nil
    }

    @ViewBuilder private var articleItems: some View {
        button(feedFlowStrings.previousArticle, .previousArticle, isAvailable: article?.canGoPrevious == true)
            .keyboardShortcut("[", modifiers: [.command, .option])
        button(feedFlowStrings.nextArticle, .nextArticle, isAvailable: article?.canGoNext == true)
            .keyboardShortcut("]", modifiers: [.command, .option])

        Divider()

        button(
            article?.isBookmarked == true ? feedFlowStrings.menuRemoveFromBookmark : feedFlowStrings.menuAddToBookmark,
            .toggleBookmark,
            isAvailable: article?.articleId != nil
        )
        .keyboardShortcut("d")
        button(
            article?.isRead == true ? feedFlowStrings.menuMarkAsUnread : feedFlowStrings.menuMarkAsRead,
            .toggleRead,
            isAvailable: article?.isRead != nil
        )
        .keyboardShortcut("u", modifiers: [.command, .shift])

        Divider()

        button(feedFlowStrings.readerModeFallbackOpenBrowserButton, .openInBrowser, isAvailable: article?.url != nil)
            .keyboardShortcut("o", modifiers: [.command, .shift])
        button(feedFlowStrings.menuCopyLink, .copyLink, isAvailable: article?.url != nil)
            .keyboardShortcut("c", modifiers: [.command, .shift])
    }

    private func button(_ title: String, _ action: MenuAction, isAvailable: Bool = true) -> some View {
        Button(title) {
            appState?.perform(action)
        }
        .disabled(appState == nil || !isAvailable)
    }
}

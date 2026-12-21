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

    private func button(_ title: String, _ action: MenuAction, isAvailable: Bool = true) -> some View {
        Button(title) {
            appState?.perform(action)
        }
        .disabled(appState == nil || !isAvailable)
    }
}

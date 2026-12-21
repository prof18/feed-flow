import SwiftUI

/// What the Article menu needs to know about the article open in the reader.
struct ArticleMenuState: Equatable {
    /// The reader that published it: a reader that goes away must not clear the state of the one replacing it.
    let ownerId: UUID
    /// Nil while the article loads: the reader still holds the previous article then.
    let articleId: String?
    let isBookmarked: Bool
    let isRead: Bool?
    let canGoPrevious: Bool
    let canGoNext: Bool
    let url: URL?
}

/// Publishes the open article to the Article menu while its reader is on screen, and hands it the chosen commands.
struct ArticleMenuModifier: ViewModifier {
    @Environment(AppState.self)
    private var appState
    @State private var isOnScreen = false

    let state: ArticleMenuState
    let perform: (MenuAction) -> Void

    func body(content: Content) -> some View {
        content
            .onAppear {
                isOnScreen = true
                appState.articleMenu = state
            }
            .onDisappear {
                isOnScreen = false
                if appState.articleMenu?.ownerId == state.ownerId {
                    appState.articleMenu = nil
                }
            }
            .onChange(of: state) { _, newState in
                if isOnScreen {
                    appState.articleMenu = newState
                }
            }
            .onChange(of: appState.menuRequest) { _, request in
                if isOnScreen, let request {
                    perform(request.action)
                }
            }
    }
}

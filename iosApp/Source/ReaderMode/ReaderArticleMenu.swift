import FeedFlowKit
import SwiftUI
import UIKit

/// Publishes the reader's article to the Article menu and runs the commands chosen there.
struct ReaderArticleMenu: ViewModifier {
    @Environment(AppState.self)
    private var appState

    @State private var ownerId = UUID()

    let viewModel: ReaderModeViewModel
    /// Nil while the article loads.
    let articleId: String?
    let isBookmarked: Bool
    let readState: ArticleReadState?
    let canGoPrevious: Bool
    let canGoNext: Bool
    let url: URL?
    let setBookmarked: (Bool) -> Void
    let openInBrowser: (URL) -> Void

    func body(content: Content) -> some View {
        content.modifier(ArticleMenuModifier(state: state, perform: perform))
    }

    private var state: ArticleMenuState {
        ArticleMenuState(
            ownerId: ownerId,
            articleId: articleId,
            isBookmarked: isBookmarked,
            isRead: articleId != nil && readState?.articleId == articleId ? readState?.isRead : nil,
            canGoPrevious: canGoPrevious,
            canGoNext: canGoNext,
            url: url
        )
    }

    private func perform(_ action: MenuAction) {
        let article = state
        switch action {
        case .previousArticle:
            viewModel.navigateToPreviousArticle()
        case .nextArticle:
            viewModel.navigateToNextArticle()
        case .toggleBookmark:
            setBookmarked(!isBookmarked)
        case .toggleRead:
            if let articleId = article.articleId, let isRead = article.isRead {
                viewModel.updateReadStatus(feedItemId: FeedItemId(id: articleId), isRead: !isRead)
            }
        case .openInBrowser:
            if let url = article.url {
                openInBrowser(url)
            }
        case .copyLink:
            if let url = article.url {
                UIPasteboard.general.url = url
                appState.snackbarQueue.append(
                    SnackbarData(title: feedFlowStrings.linkCopiedSuccess, subtitle: nil, showBanner: true)
                )
            }
        default:
            break
        }
    }
}

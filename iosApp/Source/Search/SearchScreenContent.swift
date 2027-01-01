import FeedFlowKit
import Foundation
import SwiftUI

struct SearchScreenContent: View {
    @Environment(\.openURL)
    private var openURL
    @Environment(BrowserSelector.self)
    private var browserSelector
    @Environment(AppState.self)
    private var appState
    @Environment(\.dismiss)
    private var dismiss

    @Binding var searchText: String
    let searchState: SearchState
    let searchFilter: SearchFilter
    let currentFeedFilter: FeedFilter?
    let feedFontSizes: FeedFontSizes
    let swipeActions: SwipeActions
    var feedItemDisplaySettings = FeedItemDisplaySettings(
        isHideUnreadDotEnabled: false,
        isHideFeedSourceEnabled: false,
        descriptionLineLimit: .three
    )

    @State private var isPresented = true
    @State private var pendingMarkAllFeedItemId: String = ""
    @State private var showMarkAllAboveConfirmation = false
    @State private var showMarkAllBelowConfirmation = false
    @State private var feedSourceToEdit: EditFeedSheetItem?

    let readerModeViewModel: ReaderModeViewModel
    let onReaderModeNavigate: (() -> Void)?
    let onSearchFilterSelected: (SearchFilter) -> Void
    let onBookmarkClick: (FeedItemId, Bool) -> Void
    let onReadStatusClick: (FeedItemId, Bool) -> Void
    let onMarkAllAboveAsRead: (String) -> Void
    let onMarkAllBelowAsRead: (String) -> Void
    let articleReveal: ArticleRevealRequest?
    let onArticleRevealed: (ArticleRevealRequest) -> Void

    @State private var isOnScreen = false

    private var scopes: [SearchFilter] {
        if currentFeedFilter?.label != nil {
            return [.currentFeed, .all, .unread, .read, .bookmarks]
        }
        return [.all, .unread, .read, .bookmarks]
    }

    var body: some View {
        VStack(spacing: 0) {
            SearchFilterChipsRow(
                filters: scopes,
                selectedFilter: searchFilter,
                label: { $0.label(currentFeedLabel: currentFeedFilter?.label) },
                onFilterSelected: onSearchFilterSelected
            )

            makeSearchContent()
        }
        .navigationTitle(feedFlowStrings.searchButtonContentDescription)
        .navigationBarTitleDisplayMode(.inline)
        .searchable(text: $searchText, isPresented: $isPresented, placement: .toolbar)
        // Cancel leaves the screen: iOS clears the query before this runs. Opening a result keeps the
        // query, so it stays.
        .onChange(of: isPresented) {
            if !isPresented, isOnScreen, searchText.isEmpty {
                dismiss()
            }
        }
        .confirmationDialog(
            title: feedFlowStrings.markAllAboveAsReadConfirmationTitle,
            message: feedFlowStrings.markAllAboveAsReadConfirmationMessage,
            confirmLabel: feedFlowStrings.menuMarkAsRead,
            isPresented: $showMarkAllAboveConfirmation,
            onConfirm: {
                onMarkAllAboveAsRead(pendingMarkAllFeedItemId)
            }
        )
        .confirmationDialog(
            title: feedFlowStrings.markAllBelowAsReadConfirmationTitle,
            message: feedFlowStrings.markAllBelowAsReadConfirmationMessage,
            confirmLabel: feedFlowStrings.menuMarkAsRead,
            isPresented: $showMarkAllBelowConfirmation,
            onConfirm: {
                onMarkAllBelowAsRead(pendingMarkAllFeedItemId)
            }
        )
        .onScreenMenuRequest(of: appState) {
            feedSourceToEdit = nil
        }
        .sheet(item: $feedSourceToEdit) { item in
            NavigationStack {
                EditFeedScreen(feedSource: item.feedSource)
            }
            .environment(appState)
            .environment(browserSelector)
            .toggleStyle(BlueToggleStyle())
            .showsMenuScreen(.feedSettings, in: appState)
            .snackbarPresentationSurface(in: appState)
        }
    }

    func makeSearchContent() -> some View {
        ScrollViewReader { proxy in
            Group {
                makeSearchStateContent()
            }
            .onAppear { isOnScreen = true }
            .onDisappear { isOnScreen = false }
            // Keyed on the result state too, so a request that lands before the results is retried.
            .onChange(of: articleRevealKey, initial: true) {
                guard isOnScreen, let request = articleReveal, request.source == .search else { return }
                // No search has produced results yet: keep the request pending.
                if case .emptyState = onEnum(of: searchState) {
                    return
                }
                if case let .dataFound(state) = onEnum(of: searchState),
                   state.items.contains(where: { $0.id == request.articleId }) {
                    // Anchored to the top: the list runs under the keyboard, so a minimal scroll
                    // would count a row behind it as visible.
                    withAnimation {
                        proxy.scrollTo(request.articleId, anchor: .top)
                    }
                }
                onArticleRevealed(request)
            }
        }
    }

    private var articleRevealKey: String? {
        guard isOnScreen, let articleReveal else { return nil }
        return "\(articleReveal.articleId)#\(searchStateKey)"
    }

    private var searchStateKey: String {
        switch onEnum(of: searchState) {
        case .emptyState:
            "empty"
        case .noDataFound:
            "none"
        case let .dataFound(state):
            "found-\(state.items.count)"
        }
    }

    @ViewBuilder
    private func makeSearchStateContent() -> some View {
        switch onEnum(of: searchState) {
        case .emptyState:
            ContentUnavailableView(
                label: {
                    Label(feedFlowStrings.searchEmptyTitle, systemImage: "magnifyingglass")
                },
                description: {
                    Text(feedFlowStrings.searchEmptySubtitle)
                }
            )

        case let .noDataFound(state):
            ContentUnavailableView.search(text: state.searchQuery)

        case let .dataFound(state):
            makeSearchFoundContent(state: state)
        }
    }

    @ViewBuilder
    private func makeSearchFoundContent(state: SearchState.DataFound) -> some View {
        let items = Array(state.items.enumerated())
        List {
            ForEach(items, id: \.element.id) { index, feedItem in
                makeSearchResultRow(feedItem: feedItem, index: index)
            }
        }
        .listStyle(PlainListStyle())
    }

    private func makeSearchResultRow(feedItem: FeedItem, index: Int) -> some View {
        Button {
            handleSearchItemTap(feedItem: feedItem)
        } label: {
            FeedItemView(
                feedItem: feedItem,
                index: index,
                feedFontSizes: feedFontSizes,
                feedLayout: currentFeedLayout,
                feedItemDisplaySettings: feedItemDisplaySettings
            )
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier(FeedItemAccessibilityIdentifiers.row(feedItem.id))
        .accessibilityValue(feedItem.accessibilityState(strings: feedFlowStrings) ?? "")
        .id(feedItem.id)
        .contentShape(Rectangle())
        .listRowInsets(EdgeInsets())
        .hoverEffect()
        .modifier(
            FeedItemSwipeActions(
                feedItem: feedItem,
                swipeActions: swipeActions,
                onBookmarkClick: onBookmarkClick,
                onReadStatusClick: onReadStatusClick
            )
        )
        .contextMenu {
            FeedItemContextMenu(
                feedItem: feedItem,
                onBookmarkClick: onBookmarkClick,
                onReadStatusClick: onReadStatusClick,
                onMarkAllAboveAsRead: { feedItemId in
                    pendingMarkAllFeedItemId = feedItemId
                    showMarkAllAboveConfirmation = true
                },
                onMarkAllBelowAsRead: { feedItemId in
                    pendingMarkAllFeedItemId = feedItemId
                    showMarkAllBelowConfirmation = true
                },
                onOpenFeedSettings: { feedSource in
                    feedSourceToEdit = EditFeedSheetItem(feedSource: feedSource)
                }
            )
            .environment(browserSelector)
            .environment(appState)
        }
    }

    private var currentFeedLayout: FeedLayout {
        guard case let .dataFound(state) = onEnum(of: searchState) else {
            return .list
        }
        return state.feedLayout
    }

    private func handleSearchItemTap(feedItem: FeedItem) {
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
            readerModeViewModel.loadReaderContent(urlInfo: urlInfo)
            navigateToReaderMode()
            onReadStatusClick(FeedItemId(id: feedItem.id), true)
            return
        }

        guard let url = URL(string: feedItem.url) else {
            onReadStatusClick(FeedItemId(id: feedItem.id), true)
            return
        }

        switch browserSelector.resolvedOpenMode(for: urlInfo) {
        case .fullArticle, .feedContent:
            readerModeViewModel.loadReaderContent(urlInfo: urlInfo)
            navigateToReaderMode()
        case .internalBrowser:
            if browserSelector.isValidForInAppBrowser(url) {
                appState.openInAppBrowser(url: url)
            } else {
                openURL(browserSelector.getUrlForArticleBrowser(stringUrl: feedItem.url))
            }
        default:
            if browserSelector.opensArticleInApp(for: .preferredBrowser),
               browserSelector.isValidForInAppBrowser(url) {
                appState.openInAppBrowser(url: url)
            } else {
                openURL(browserSelector.getUrlForArticleBrowser(stringUrl: feedItem.url))
            }
        }
        onReadStatusClick(FeedItemId(id: feedItem.id), true)
    }

    private func navigateToReaderMode() {
        if let navigate = onReaderModeNavigate {
            navigate()
        } else {
            appState.navigate(route: CommonViewRoute.readerMode)
        }
    }
}

private extension SearchFilter {
    func label(currentFeedLabel: String?) -> String {
        switch self {
        case .currentFeed:
            return currentFeedLabel ?? feedFlowStrings.searchFilterAll
        case .all:
            return feedFlowStrings.searchFilterAll
        case .unread:
            return feedFlowStrings.searchFilterUnread
        case .read:
            return feedFlowStrings.searchFilterRead
        case .bookmarks:
            return feedFlowStrings.searchFilterBookmarks
        }
    }
}

private extension FeedFilter {
    var label: String {
        switch self {
        case let category as FeedFilter.Category:
            return category.feedCategory.title
        case let source as FeedFilter.Source:
            return source.feedSource.title
        case is FeedFilter.Uncategorized:
            return feedFlowStrings.noCategory
        case is FeedFilter.Read:
            return feedFlowStrings.searchFilterRead
        case is FeedFilter.Bookmarks:
            return feedFlowStrings.searchFilterBookmarks
        default:
            return feedFlowStrings.searchFilterAll
        }
    }
}

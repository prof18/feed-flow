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

    @Binding var searchText: String
    let searchState: SearchState
    let searchFilter: SearchFilter
    let currentFeedFilter: FeedFilter?
    let feedFontSizes: FeedFontSizes
    var feedItemDisplaySettings = FeedItemDisplaySettings(
        isHideUnreadDotEnabled: false,
        isHideFeedSourceEnabled: false,
        descriptionLineLimit: .three
    )

    @State private var isPresented = true
    @State private var pendingMarkAllFeedItemId: String = ""
    @State private var showMarkAllAboveConfirmation = false
    @State private var showMarkAllBelowConfirmation = false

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

    var body: some View {
        VStack(spacing: 0) {
            SearchFilterChipsRow(
                selectedFilter: searchFilter,
                currentFeedFilter: currentFeedFilter,
                onFilterSelected: { filter in
                    onSearchFilterSelected(filter)
                }
            )

            makeSearchContent()
        }
        .searchable(text: $searchText, isPresented: $isPresented, placement: .toolbar)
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
                if case .emptyState = onEnum(of: searchState) { return }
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
                    Label(feedFlowStrings.searchHintTitle, systemImage: "magnifyingglass")
                },
                description: {
                    Text(feedFlowStrings.searchHintSubtitle)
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

    @ViewBuilder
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
        .contextMenu {
            makeSearchItemContextMenu(feedItem: feedItem)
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

    @ViewBuilder
    private func makeSearchItemContextMenu(feedItem: FeedItem) -> some View {
        VStack {
            makeMarkAllAboveAsReadButton(feedItem: feedItem)
            makeMarkAllBelowAsReadButton(feedItem: feedItem)
            Divider()
            if feedItem.commentsUrl != nil {
                makeCommentsButton(feedItem: feedItem)
                Divider()
            }
            makeBookmarkButton(feedItem: feedItem)
            makeReadUnreadButton(feedItem: feedItem)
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
            pendingMarkAllFeedItemId = feedItem.id
            showMarkAllAboveConfirmation = true
        } label: {
            Label(feedFlowStrings.menuMarkAllAboveAsRead, systemImage: "chevron.up.2")
        }
    }

    @ViewBuilder
    private func makeMarkAllBelowAsReadButton(feedItem: FeedItem) -> some View {
        Button {
            pendingMarkAllFeedItemId = feedItem.id
            showMarkAllBelowConfirmation = true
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
                if browserSelector.openInAppBrowser() {
                    if let url = URL(string: commentsUrl) {
                        if browserSelector.isValidForInAppBrowser(url) {
                            appState.openInAppBrowser(url: url)
                        } else {
                            openURL(browserSelector.getUrlForDefaultBrowser(stringUrl: commentsUrl))
                        }
                    }
                } else {
                    openURL(browserSelector.getUrlForDefaultBrowser(stringUrl: commentsUrl))
                }
            } label: {
                Label(feedFlowStrings.menuOpenComments, systemImage: "bubble.left.and.bubble.right")
            }
        }
    }
}

private struct SearchFilterChipsRow: View {
    let selectedFilter: SearchFilter
    let currentFeedFilter: FeedFilter?
    let onFilterSelected: (SearchFilter) -> Void

    private var currentFeedLabel: String? {
        currentFeedFilter?.label
    }

    private var filters: [SearchFilter] {
        if currentFeedLabel != nil {
            return [.currentFeed, .all, .read, .bookmarks]
        }
        return [.all, .read, .bookmarks]
    }

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(filters, id: \.self) { filter in
                    SearchFilterChip(
                        label: filter.label(currentFeedLabel: currentFeedLabel),
                        isSelected: filter == selectedFilter,
                        accessibilityIdentifier: SearchAccessibilityIdentifiers.filter(filter),
                        onTap: {
                            onFilterSelected(filter)
                        }
                    )
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 8)
        }
    }
}

private struct SearchFilterChip: View {
    let label: String
    let isSelected: Bool
    let accessibilityIdentifier: String
    let onTap: () -> Void

    var body: some View {
        Button(action: onTap) {
            Text(label)
                .font(.subheadline)
                .fontWeight(isSelected ? .semibold : .regular)
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
                .background(
                    RoundedRectangle(cornerRadius: 8)
                        .fill(isSelected ? Color.accentColor.opacity(0.15) : Color.clear)
                )
                .overlay(
                    RoundedRectangle(cornerRadius: 8)
                        .stroke(
                            isSelected ? Color.accentColor : Color.secondary.opacity(0.3),
                            lineWidth: isSelected ? 1.5 : 1
                        )
                )
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(label)
        .accessibilityAddTraits(isSelected ? [.isSelected] : [])
        .accessibilityIdentifier(accessibilityIdentifier)
    }
}

private extension SearchFilter {
    func label(currentFeedLabel: String?) -> String {
        switch self {
        case .currentFeed:
            return currentFeedLabel ?? feedFlowStrings.searchFilterAll
        case .all:
            return feedFlowStrings.searchFilterAll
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

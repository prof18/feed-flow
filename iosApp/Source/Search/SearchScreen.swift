import FeedFlowKit
import SwiftUI

struct SearchScreen: View {
    @Environment(AppState.self)
    private var appState

    @StateObject private var vmStoreOwner = VMStoreOwner<SearchViewModel>(Deps.shared.getSearchViewModel())

    @State private var searchText = ""

    @State private var searchState: SearchState = .EmptyState()

    @State private var searchFilter: SearchFilter = .all

    @State private var currentFeedFilter: FeedFilter?

    @State private var feedFontSizes: FeedFontSizes = defaultFeedFontSizes()

    @State private var swipeActions: SwipeActions = .init(leftSwipeAction: .none, rightSwipeAction: .none)

    @State private var articleReveal: ArticleRevealRequest?

    @State private var feedItemDisplaySettings = FeedItemDisplaySettings(
        isHideUnreadDotEnabled: false,
        isHideFeedSourceEnabled: false,
        descriptionLineLimit: .three
    )

    let readerModeViewModel: ReaderModeViewModel
    let onReaderModeNavigate: (() -> Void)?

    init(
        readerModeViewModel: ReaderModeViewModel,
        onReaderModeNavigate: (() -> Void)?
    ) {
        self.readerModeViewModel = readerModeViewModel
        self.onReaderModeNavigate = onReaderModeNavigate
    }

    var body: some View {
        SearchScreenContent(
            searchText: $searchText,
            searchState: searchState,
            searchFilter: searchFilter,
            currentFeedFilter: currentFeedFilter,
            feedFontSizes: feedFontSizes,
            swipeActions: swipeActions,
            feedItemDisplaySettings: feedItemDisplaySettings,
            readerModeViewModel: readerModeViewModel,
            onReaderModeNavigate: onReaderModeNavigate,
            onSearchFilterSelected: { filter in
                vmStoreOwner.instance.updateSearchFilter(filter: filter)
            },
            onBookmarkClick: { feedItemId, isBookmarked in
                vmStoreOwner.instance.onBookmarkClick(feedItemId: feedItemId, bookmarked: isBookmarked)
            },
            onReadStatusClick: { feedItemId, isRead in
                vmStoreOwner.instance.onReadStatusClick(feedItemId: feedItemId, read: isRead)
            },
            onMarkAllAboveAsRead: { feedItemId in
                vmStoreOwner.instance.markAllAboveAsRead(targetItemId: feedItemId)
            },
            onMarkAllBelowAsRead: { feedItemId in
                vmStoreOwner.instance.markAllBelowAsRead(targetItemId: feedItemId)
            },
            articleReveal: articleReveal,
            onArticleRevealed: { [readerModeViewModel] request in
                readerModeViewModel.onArticleRevealed(request: request)
            }
        )
        .onChange(of: searchText) {
            vmStoreOwner.instance.updateSearchQuery(query: searchText)
        }
        .task {
            for await request in readerModeViewModel.articleRevealState {
                articleReveal = request
            }
        }
        .task {
            for await state in vmStoreOwner.instance.searchQueryState {
                self.searchText = state
            }
        }
        .task {
            for await state in vmStoreOwner.instance.searchState {
                self.searchState = state
            }
        }
        .task {
            for await state in vmStoreOwner.instance.feedFontSizeState {
                self.feedFontSizes = state
            }
        }
        .task {
            for await state in vmStoreOwner.instance.swipeActions {
                self.swipeActions = state
            }
        }
        .task {
            for await state in vmStoreOwner.instance.searchFilterState {
                self.searchFilter = state
            }
        }
        .task {
            for await state in vmStoreOwner.instance.searchFeedFilterState {
                self.currentFeedFilter = state
            }
        }
        .task {
            for await state in vmStoreOwner.instance.feedItemDisplaySettings {
                self.feedItemDisplaySettings = state
            }
        }
        .task {
            for await state in vmStoreOwner.instance.errorState {
                switch onEnum(of: state) {
                case let .databaseError(errorState):
                    self.appState.snackbarQueue.append(
                        SnackbarData(
                            title: feedFlowStrings.databaseErrorMessage(errorCode: errorState.errorCode),
                            subtitle: nil,
                            showBanner: true
                        )
                    )
                    
                case let .syncError(errorState):
                    self.appState.snackbarQueue.append(
                        SnackbarData(
                            title: feedFlowStrings.syncErrorMessage(errorState.errorCode.code),
                            subtitle: nil,
                            showBanner: true
                        )
                    )
                    
                case .deleteFeedSourceError:
                    self.appState.snackbarQueue.append(
                        SnackbarData(
                            title: feedFlowStrings.deleteFeedSourceError,
                            subtitle: nil,
                            showBanner: true
                        )
                    )

                case .offline:
                    self.appState.snackbarQueue.append(
                        SnackbarData(
                            title: feedFlowStrings.offlineRefreshMessage,
                            subtitle: nil,
                            showBanner: true
                        )
                    )
                }
            }
        }
    }
}

//
//  HomeScreen.swift
//  FeedFlow
//
//  Created by Marco Gomiero on 27/03/23.
//  Copyright © 2023 FeedFlow. All rights reserved.
//

import FeedFlowKit
import SwiftUI

struct HomeScreen: View {
    @Environment(\.appState)
    private var appState
    @Environment(\.scenePhase)
    private var scenePhase

    @State private var loadingState: FeedUpdateStatus?

    /// Converted once per update instead of on every render.
    @State private var feedState: [FeedItem] = []

    @State private var feedListState = FeedListState(
        switchId: 0,
        feedFilter: FeedFilter.Timeline(),
        items: [],
        isSwitchingFeed: false
    )

    @State private var showLoading = true

    @State private var sheetToShow: HomeSheetToShow?

    @State private var unreadCount: UnreadCount?

    @State private var pendingNewArticlesCount = 0

    @State private var articleReveal: ArticleRevealRequest?

    @State private var isUnreadCountHidden = false

    @State private var showFeedSyncButton = false

    @State private var feedFontSizes: FeedFontSizes = defaultFeedFontSizes()

    @State private var swipeActions: SwipeActions = .init(leftSwipeAction: .none, rightSwipeAction: .none)

    @State private var feedLayout: FeedLayout = .list
    @State private var isGridLayoutEnabled = false

    @State private var nextFeedPreviewState: NextFeedPreviewState = .NextFeedPreviewDisabledState()

    @State private var feedItemDisplaySettings = FeedItemDisplaySettings(
        isHideUnreadDotEnabled: false,
        isHideFeedSourceEnabled: false,
        descriptionLineLimit: .three
    )

    @State private var viewMenuState = HomeViewMenuState(
        feedOrder: .newestFirst,
        showReadArticlesTimeline: false
    )

    @Binding var toggleListScroll: Bool

    @Binding var showSettings: Bool

    @Binding var columnVisibility: NavigationSplitViewVisibility

    let indexHolder: HomeListIndexHolder
    let homeViewModel: HomeViewModel
    let readerModeViewModel: ReaderModeViewModel
    let onReaderModeNavigate: (() -> Void)?

    let openDrawer: () -> Void
    var onSidebarSelectionChanged: ((FeedFilter) -> Void)?

    var body: some View {
        HomeContent(
            indexHolder: indexHolder,
            loadingState: loadingState,
            feedState: feedState,
            isSwitchingFeed: feedListState.isSwitchingFeed,
            switchId: feedListState.switchId,
            showLoading: showLoading,
            unreadCount: unreadCount?.countFor(feedListState: feedListState).map { Int(truncating: $0) },
            isUnreadCountHidden: isUnreadCountHidden,
            sheetToShow: $sheetToShow,
            toggleListScroll: toggleListScroll,
            currentFeedFilter: feedListState.feedFilter,
            showSettings: showSettings,
            showFeedSyncButton: showFeedSyncButton,
            columnVisibility: columnVisibility,
            feedFontSizes: feedFontSizes,
            swipeActions: swipeActions,
            feedLayout: feedLayout,
            isGridLayoutEnabled: isGridLayoutEnabled,
            nextFeedPreviewState: nextFeedPreviewState,
            feedItemDisplaySettings: feedItemDisplaySettings,
            viewMenuState: viewMenuState,
            pendingNewArticlesCount: pendingNewArticlesCount,
            onRefresh: { [homeViewModel] in
                homeViewModel.refreshCurrentFilter()
            },
            onMarkAllReadClick: { [homeViewModel] feedFilter in
                homeViewModel.markAllRead(feedFilter: feedFilter)
            },
            onDeleteOldFeedClick: { [homeViewModel] feedFilter in
                homeViewModel.deleteOldFeedItems(feedFilter: feedFilter)
            },
            deleteAllFeeds: { [homeViewModel] in
                homeViewModel.deleteAllFeeds()
            },
            requestNewPage: { [homeViewModel] in
                homeViewModel.requestNewFeedsPage()
            },
            onItemClick: { [homeViewModel] feedItemClickedInfo in
                homeViewModel.markAsRead(feedItemId: feedItemClickedInfo.id)
            },
            onReaderModeClick: onReaderModeClick,
            onBookmarkClick: { [homeViewModel] feedItemId, isBookmarked in
                homeViewModel.updateBookmarkStatus(feedItemId: feedItemId, bookmarked: isBookmarked)
            },
            onReadStatusClick: { [homeViewModel] feedItemId, isRead in
                homeViewModel.updateReadStatus(feedItemId: feedItemId, read: isRead)
            },
            onMarkAllAboveAsRead: { [homeViewModel] feedItemId in
                homeViewModel.markAllAboveAsRead(feedItemId: feedItemId)
            },
            onMarkAllBelowAsRead: { [homeViewModel] feedItemId in
                homeViewModel.markAllBelowAsRead(feedItemId: feedItemId)
            },
            onBackToTimelineClick: { [homeViewModel] in
                homeViewModel.onFeedFilterSelected(selectedFeedFilter: FeedFilter.Timeline())
            },
            onNavigateToNextFeed: {
                toggleListScroll.toggle()
                if let nextFeed = homeViewModel.nextFeedPreviewState.value
                    as? NextFeedPreviewState.NextFeedPreviewEnabledState {
                    onSidebarSelectionChanged?(nextFeed.feedFilter)
                }
                homeViewModel.onNavigateToNextFeed()
            },
            onFeedSyncClick: { [homeViewModel] in
                homeViewModel.enqueueBackup()
            },
            openDrawer: openDrawer,
            onFeedOrderChange: { [homeViewModel] order in
                homeViewModel.updateFeedOrder(order: order)
            },
            onShowReadArticlesTimelineChange: { [homeViewModel] value in
                homeViewModel.updateShowReadArticlesTimeline(value: value)
            },
            onShowNewArticlesClick: { [homeViewModel] in
                homeViewModel.onShowNewArticlesClicked()
            },
            articleReveal: articleReveal,
            onArticleRevealed: { [readerModeViewModel] request in
                readerModeViewModel.onArticleRevealed(request: request)
            }
        )
        .refreshable { [homeViewModel] in
            homeViewModel.refreshCurrentFilter()
        }
        .task {
            for await request in readerModeViewModel.articleRevealState {
                articleReveal = request
            }
        }
        .task {
            for await state in homeViewModel.loadingState {
                let isLoading = state.isLoading() || state is DownloadingOlderArticlesStatus
                withAnimation {
                    self.showLoading = isLoading
                }
                self.loadingState = state
            }
        }
        .task {
            for await state in homeViewModel.errorState {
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
                            showBanner: true,
                            action: errorState.canRetry ? retryRefreshAction() : nil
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
                            showBanner: true,
                            action: retryRefreshAction()
                        )
                    )
                }
            }
        }
        .task {
            for await state in homeViewModel.feedListState {
                self.feedListState = state
                self.feedState = state.items
            }
        }
        .task {
            for await state in homeViewModel.unreadCountFlow {
                self.unreadCount = state
            }
        }
        .task {
            for await state in homeViewModel.pendingNewArticlesState {
                self.pendingNewArticlesCount = Int(truncating: state)
            }
        }
        .task {
            for await state in homeViewModel.isUnreadCountHidden {
                self.isUnreadCountHidden = state as? Bool ?? false
            }
        }
        .task {
            for await state in homeViewModel.isSyncUploadRequired {
                self.showFeedSyncButton = state as? Bool ?? false
            }
        }
        .task {
            for await state in homeViewModel.feedFontSizeState {
                self.feedFontSizes = state
            }
        }
        .task {
            for await state in homeViewModel.swipeActions {
                self.swipeActions = state
            }
        }
        .task {
            for await state in homeViewModel.feedLayout {
                self.feedLayout = state
            }
        }
        .task {
            for await state in homeViewModel.isGridLayoutEnabled {
                self.isGridLayoutEnabled = state as? Bool ?? false
            }
        }
        .task {
            for await state in homeViewModel.nextFeedPreviewState {
                self.nextFeedPreviewState = state
            }
        }
        .task {
            for await state in homeViewModel.feedItemDisplaySettings {
                self.feedItemDisplaySettings = state
            }
        }
        .task {
            for await state in homeViewModel.viewMenuState {
                self.viewMenuState = state
            }
        }
        .onChange(of: scenePhase) {
            switch scenePhase {
            case .background:
                homeViewModel.onAppBackgrounded()
            default:
                break
            }
        }
    }

    private func retryRefreshAction() -> SnackbarAction {
        SnackbarAction(label: feedFlowStrings.retryButton) { [homeViewModel] in
            homeViewModel.refreshCurrentFilter()
        }
    }

    private var onReaderModeClick: (FeedItemUrlInfo) -> Void {
        if let navigate = onReaderModeNavigate {
            return { [homeViewModel, readerModeViewModel, navigate] urlInfo in
                homeViewModel.markAsRead(feedItemId: urlInfo.id)
                readerModeViewModel.loadReaderContent(urlInfo: urlInfo)
                navigate()
            }
        }

        return { [homeViewModel, readerModeViewModel, appState] urlInfo in
            homeViewModel.markAsRead(feedItemId: urlInfo.id)
            readerModeViewModel.loadReaderContent(urlInfo: urlInfo)
            appState.navigate(route: CommonViewRoute.readerMode)
        }
    }
}

//
//  HomeScreenContent.swift
//  FeedFlow
//
//  Created by Marco Gomiero on 15/01/24.
//  Copyright © 2024. All rights reserved.
//

import FeedFlowKit
import SwiftUI

struct HomeContent: View {
    @Environment(\.appState)
    var appState
    @Environment(\.browserSelector)
    private var browserSelector
    @Environment(\.horizontalSizeClass)
    private var horizontalSizeClass
    @Environment(\.verticalSizeClass)
    var verticalSizeClass
    @Environment(\.dynamicTypeSize)
    var dynamicTypeSize

    @Environment(\.dismiss)
    private var dismiss
    @Environment(\.openURL)
    private var openURL

    let indexHolder: HomeListIndexHolder
    let loadingState: FeedUpdateStatus?
    let feedState: [FeedItem]
    let isSwitchingFeed: Bool
    let switchId: Int32
    let showLoading: Bool
    /// Nil until the count of the selected feed has loaded.
    let unreadCount: Int?
    let isUnreadCountHidden: Bool
    @Binding var sheetToShow: HomeSheetToShow?
    let toggleListScroll: Bool
    let currentFeedFilter: FeedFilter
    let showSettings: Bool
    let showFeedSyncButton: Bool
    let columnVisibility: NavigationSplitViewVisibility
    let feedFontSizes: FeedFontSizes
    let swipeActions: SwipeActions
    let feedLayout: FeedLayout
    let isGridLayoutEnabled: Bool
    let nextFeedPreviewState: NextFeedPreviewState
    let feedItemDisplaySettings: FeedItemDisplaySettings
    let viewMenuState: HomeViewMenuState
    let pendingNewArticlesCount: Int

    @State private var windowWidth: CGFloat = .infinity
    @State private var keepsLoadingHeaderSpace = false
    @State private var switchLoadingPhase: DelayedLoadingPhase = .ready
    @State private var showMarkAllReadDialog = false
    @State private var showClearOldArticlesDialog = false
    @State private var showViewOptionsSheet = false
    @State private var selectedArticleId: String?

    let onRefresh: () -> Void
    let onMarkAllReadClick: (FeedFilter) -> Void
    let onDeleteOldFeedClick: (FeedFilter) -> Void
    let deleteAllFeeds: () -> Void
    let requestNewPage: () -> Void
    let onItemClick: (FeedItemUrlInfo) -> Void
    let onReaderModeClick: (FeedItemUrlInfo) -> Void
    let onBookmarkClick: (FeedItemId, Bool) -> Void
    let onReadStatusClick: (FeedItemId, Bool) -> Void
    let onMarkAllAboveAsRead: (String) -> Void
    let onMarkAllBelowAsRead: (String) -> Void
    let onBackToTimelineClick: () -> Void
    let onNavigateToNextFeed: () -> Void
    let onFeedSyncClick: () -> Void
    let openDrawer: () -> Void
    let onFeedOrderChange: (FeedOrder) -> Void
    let onShowReadArticlesTimelineChange: (Bool) -> Void
    let onShowNewArticlesClick: () -> Void
    let articleReveal: ArticleRevealRequest?
    let onArticleRevealed: (ArticleRevealRequest) -> Void

    @State private var isOnScreen = false

    private var articleRevealKey: String? {
        guard isOnScreen, let articleReveal else { return nil }
        return "\(articleReveal.articleId)#\(feedState.count)"
    }

    var isCompactPhone: Bool {
        horizontalSizeClass == .compact
    }

    var showsSearchInMenu: Bool {
        mergesSearchIntoMenu(
            hasWindowControls: isiOS26OrLater() && UIDevice.current.userInterfaceIdiom == .pad,
            windowWidth: windowWidth,
            headerWidth: compactPhoneHeaderMaxWidth
        )
    }

    private var showNewArticlesPill: Bool {
        pendingNewArticlesCount > 0 && loadingState?.isLoading() != true
    }

    /// Older articles can take minutes, so they leave the place to the new articles pill.
    private var showsLoadingHeader: Bool {
        showLoading && !(loadingState is DownloadingOlderArticlesStatus && showNewArticlesPill)
    }

    var shouldUseSystemNavigationTitle: Bool {
        isiOS26OrLater() && !isCompactPhone
    }

    func showDrawer() {
        if isCompactPhone {
            dismiss()
        } else {
            openDrawer()
        }
    }

    var body: some View {
        ScrollViewReader { proxy in
            feedListView(proxy: proxy)
        }
        .delayedLoadingPhase(isLoading: isSwitchingFeed, phase: $switchLoadingPhase)
        .onChange(of: switchId) {
            indexHolder.clear()
        }
        .modifier(BulkActionDialogs(
            feedFilter: currentFeedFilter,
            showMarkAllRead: $showMarkAllReadDialog,
            showDeleteOldArticles: $showClearOldArticlesDialog,
            onMarkAllRead: onMarkAllReadClick,
            onDeleteOldArticles: onDeleteOldFeedClick
        ))
        .onChange(of: appState.redrawAfterFeedSourceEdit) {
            onRefresh()
        }
        .onChange(of: appState.addFeedLinkRevision) {
            sheetToShow = nil
            showViewOptionsSheet = false
        }
        .onScreenMenuRequest(of: appState) {
            sheetToShow = nil
            showViewOptionsSheet = false
        }
        .sheet(item: $sheetToShow) { item in
            sheetContent(item)
                .showsMenuScreen(item.menuAction, in: appState)
                .snackbarPresentationSurface(in: appState)
        }
        .sheet(isPresented: $showViewOptionsSheet) {
            HomeViewOptionsSheet(
                state: viewMenuState,
                onFeedOrderChange: onFeedOrderChange,
                onShowReadArticlesTimelineChange: onShowReadArticlesTimelineChange
            )
            .snackbarPresentationSurface(in: appState)
        }
        .onReceive(NotificationCenter.default.publisher(
            for: .didReceiveNotificationDeepLink,
            object: appState.widgetLinks.dismissalSender
        )) { _ in
            sheetToShow = nil
        }
    }
}

// MARK: - HomeContent Toolbar Extension

private extension HomeContent {
    var feedListBaseView: some View {
        FeedListView(
            indexHolder: indexHolder,
            loadingState: loadingState,
            feedState: feedState,
            isSwitchingFeed: isSwitchingFeed,
            switchId: switchId,
            showsSwitchSpinner: switchLoadingPhase == .spinner,
            showLoading: showsLoadingHeader,
            keepsLoadingHeaderSpace: keepsLoadingHeaderSpace,
            currentFeedFilter: currentFeedFilter,
            columnVisibility: columnVisibility,
            feedFontSizes: feedFontSizes,
            swipeActions: swipeActions,
            feedLayout: feedLayout,
            isGridLayoutEnabled: isGridLayoutEnabled,
            feedItemDisplaySettings: feedItemDisplaySettings,
            nextFeedPreviewState: nextFeedPreviewState,
            selectedArticleId: $selectedArticleId,
            onReloadClick: onRefresh,
            onAddFeedClick: {
                self.sheetToShow = .addFeed
            },
            onOtherWaysToStartClick: {
                self.sheetToShow = .noFeedSource
            },
            requestNewPage: requestNewPage,
            onItemClick: onItemClick,
            onReaderModeClick: onReaderModeClick,
            onBookmarkClick: onBookmarkClick,
            onReadStatusClick: onReadStatusClick,
            onMarkAllAboveAsRead: onMarkAllAboveAsRead,
            onMarkAllBelowAsRead: onMarkAllBelowAsRead,
            onBackToTimelineClick: onBackToTimelineClick,
            onNavigateToNextFeed: onNavigateToNextFeed,
            onMarkAllAsReadClick: { requestMarkAllReadConfirmation() },
            openDrawer: showDrawer,
            onOpenFeedSettings: { feedSource in
                sheetToShow = .editFeed(feedSource)
            }
        )
    }

    @ViewBuilder private var feedListWithFixedToolbar: some View {
        if #available(iOS 27.0, *) {
            feedListBaseView
                .toolbarMinimizationBehavior(.never, for: .navigationBar)
        } else {
            feedListBaseView
        }
    }

    @ViewBuilder
    func feedListWithToolbar(proxy: ScrollViewProxy) -> some View {
        if #available(iOS 27.1, *), isCompactPhone {
            feedListWithFixedToolbar.modifier(HomeAdaptiveCompactToolbarModifier(
                title: getNavBarTitleWithCount(feedFilter: currentFeedFilter, unreadCount: unreadCount),
                horizontalToolbar: makeCompactPhoneToolbarContent(proxy: proxy),
                verticalToolbar: makeAdaptiveCompactToolbarContent(proxy: proxy)
            ))
        } else {
            feedListWithDefaultToolbar(proxy: proxy)
        }
    }

    func feedListWithDefaultToolbar(proxy: ScrollViewProxy) -> some View {
        feedListWithFixedToolbar
            .navigationTitle(
                shouldUseSystemNavigationTitle
                    ? getNavBarTitleWithCount(feedFilter: currentFeedFilter, unreadCount: unreadCount)
                    : ""
            )
            .toolbar {
                if isCompactPhone {
                    makeCompactPhoneToolbarContent(proxy: proxy)
                } else if isiOS26OrLater() {
                    makeIOS26ToolbarContent(proxy: proxy)
                } else {
                    makeLegacyToolbarContent(proxy: proxy)
                }
            }
    }

    private func scrollToFirstArticle(proxy: ScrollViewProxy) {
        guard let id = feedState.first?.id else { return }
        proxy.scrollTo(id)
    }

    private func articleAnchor(at index: Int) -> UnitPoint {
        guard isGridLayoutEnabled,
              let columns = FeedListView.gridColumnCount(layout: feedLayout, width: windowWidth),
              columns > 1 else { return .top }
        // Centering a single card with .top shifts the whole grid sideways. Align it with its column.
        return UnitPoint(x: CGFloat(index % columns) / CGFloat(columns - 1), y: 0)
    }

    func feedListView(proxy: ScrollViewProxy) -> some View {
        feedListWithToolbar(proxy: proxy)
            // The loading view is narrower than the window, so fill it before measuring.
            .frame(maxWidth: .infinity)
            .onGeometryChange(for: CGFloat.self) { geometry in
                geometry.size.width
            } action: { width in
                windowWidth = width
            }
            .onChange(of: toggleListScroll) {
                scrollToFirstArticle(proxy: proxy)
                indexHolder.clear()
            }
            .onAppear { isOnScreen = true }
            .onDisappear { isOnScreen = false }
            // Keyed on the list size too: the reader can load more pages while Home is hidden, and the
            // request may arrive before that page does, so a missing article waits for the next list.
            .onChange(of: articleRevealKey, initial: true) {
                guard isOnScreen, let request = articleReveal, request.source == .timeline,
                      let index = feedState.firstIndex(where: { $0.id == request.articleId }) else { return }
                if !indexHolder.isVisible(id: request.articleId) {
                    withAnimation {
                        proxy.scrollTo(request.articleId, anchor: articleAnchor(at: index))
                    }
                }
                onArticleRevealed(request)
            }
            .onChange(of: currentFeedFilter) {
                selectedArticleId = nil
            }
            .onChange(of: showSettings) {
                sheetToShow = .settings
            }
            .navigationBarTitleDisplayMode(.inline)
            .navigationBarBackButtonHidden(isCompactPhone)
            .toolbar(removing: isCompactPhone ? .sidebarToggle : nil)
            .modifier(FeedScrollToTop(
                indexHolder: indexHolder,
                hasArticles: !feedState.isEmpty,
                showsLoadingHeader: showsLoadingHeader,
                keepsLoadingHeaderSpace: $keepsLoadingHeaderSpace
            ) {
                withAnimation {
                    scrollToFirstArticle(proxy: proxy)
                }
            })
            .overlay(alignment: .top) {
                newArticlesPill(proxy: proxy)
            }
            .animation(.easeInOut(duration: 0.3), value: showNewArticlesPill)
    }

    @ViewBuilder
    private func newArticlesPill(proxy: ScrollViewProxy) -> some View {
        if showNewArticlesPill {
            NewArticlesPillView(count: pendingNewArticlesCount) {
                withAnimation(.default, completionCriteria: .logicallyComplete) {
                    scrollToFirstArticle(proxy: proxy)
                    indexHolder.clear()
                } completion: {
                    onShowNewArticlesClick()
                }
            }
            .padding(.top, Spacing.small)
            .transition(.move(edge: .top).combined(with: .opacity))
        }
    }

    @ViewBuilder
    func sheetContent(_ item: HomeSheetToShow) -> some View {
        switch item {
        case .settings:
            SettingsScreen(fetchFeeds: onRefresh)
                .environment(appState)
                .environment(browserSelector)
                .preferredColorScheme(appState.colorScheme)

        case .noFeedSource:
            NoFeedsBottomSheet(
                onFeedSuggestionsClick: {
                    self.sheetToShow = .feedSuggestions
                },
                onImportExportClick: {
                    self.sheetToShow = .importExport
                }
            )
            .environment(appState)
            .environment(browserSelector)

        case .addFeed:
            NavigationStack {
                AddFeedScreen(showCloseButton: true)
            }
            .environment(appState)
            .environment(browserSelector)
            .toggleStyle(BlueToggleStyle())

        case .importExport:
            NavigationStack {
                ImportExportScreen(showCloseButton: true, fetchFeeds: onRefresh)
            }
            .environment(appState)

        case let .editFeed(source):
            NavigationStack {
                EditFeedScreen(feedSource: source)
            }
            .environment(appState)
            .environment(browserSelector)
            .toggleStyle(BlueToggleStyle())

        case .feedSuggestions:
            FeedSuggestionsScreen()
                .environment(browserSelector)
        }
    }
}

extension HomeContent {
    func requestMarkAllReadConfirmation() {
        showMarkAllReadDialog = true
    }

    func requestClearOldArticlesConfirmation() {
        showClearOldArticlesDialog = true
    }

    func requestViewOptions() {
        showViewOptionsSheet = true
    }
}

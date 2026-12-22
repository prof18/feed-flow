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
    @Environment(HomeListIndexHolder.self)
    var indexHolder
    @Environment(AppState.self)
    var appState
    @Environment(BrowserSelector.self)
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
        // Removing the loading header while scrolled away would shift the whole list,
        // so keep its space until the user is back at the top.
        .onChange(of: showLoading && indexHolder.isAwayFromTop) { _, isLoadingAwayFromTop in
            if isLoadingAwayFromTop {
                keepsLoadingHeaderSpace = true
            }
        }
        .onChange(of: indexHolder.isAwayFromTop) { _, isAwayFromTop in
            if !isAwayFromTop {
                keepsLoadingHeaderSpace = false
            }
        }
        .alert(
            BulkActionConfirmationsKt.markAllReadConfirmationTitle(feedFlowStrings, feedFilter: currentFeedFilter),
            isPresented: $showMarkAllReadDialog
        ) {
            Button(feedFlowStrings.cancelButton, role: .cancel) {}
            Button(feedFlowStrings.menuMarkAsRead) {
                onMarkAllReadClick(currentFeedFilter)
            }
            .accessibilityIdentifier(HomeAlertAccessibilityIdentifiers.markAllReadConfirmButton)
        } message: {
            Text(feedFlowStrings.markAllReadConfirmationMessage)
        }
        .alert(
            BulkActionConfirmationsKt.clearOldArticlesConfirmationTitle(feedFlowStrings, feedFilter: currentFeedFilter),
            isPresented: $showClearOldArticlesDialog
        ) {
            Button(feedFlowStrings.cancelButton, role: .cancel) {}
            Button(feedFlowStrings.deleteFeed, role: .destructive) {
                onDeleteOldFeedClick(currentFeedFilter)
            }
        } message: {
            Text(feedFlowStrings.clearOldArticlesConfirmationMessage)
        }
        .onChange(of: currentFeedFilter) {
            showMarkAllReadDialog = false
            showClearOldArticlesDialog = false
        }
        .onChange(of: appState.redrawAfterFeedSourceEdit) {
            onRefresh()
        }
        .onChange(of: appState.addFeedLinkRevision) {
            sheetToShow = nil
            showViewOptionsSheet = false
        }
        .sheet(item: $sheetToShow) { item in
            sheetContent(item)
                .snackbarPresentationSurface()
        }
        .sheet(isPresented: $showViewOptionsSheet) {
            HomeViewOptionsSheet(
                state: viewMenuState,
                onFeedOrderChange: onFeedOrderChange,
                onShowReadArticlesTimelineChange: onShowReadArticlesTimelineChange
            )
            .snackbarPresentationSurface()
        }
        .onReceive(NotificationCenter.default.publisher(for: .feedFlowRefreshFeeds)) { _ in
            onRefresh()
        }
        .onReceive(NotificationCenter.default.publisher(for: .feedFlowMarkAllRead)) { _ in
            if !(currentFeedFilter is FeedFilter.Read) {
                showMarkAllReadDialog = true
            }
        }
        .onReceive(NotificationCenter.default.publisher(
            for: .didReceiveNotificationDeepLink,
            object: appState.widgetLinks.dismissalSender
        )) { _ in
            sheetToShow = nil
        }
        .onReceive(NotificationCenter.default.publisher(for: .feedFlowClearOldArticles)) { _ in
            if !(currentFeedFilter is FeedFilter.Bookmarks) {
                showClearOldArticlesDialog = true
            }
        }
        .onReceive(NotificationCenter.default.publisher(for: .feedFlowAddFeed)) { _ in
            sheetToShow = .addFeed
        }
        .onReceive(NotificationCenter.default.publisher(for: .feedFlowEditCurrentFeed)) { _ in
            if let source = (currentFeedFilter as? FeedFilter.Source)?.feedSource {
                sheetToShow = .editFeed(source)
            }
        }
        .onReceive(NotificationCenter.default.publisher(for: .feedFlowImportExport)) { _ in
            sheetToShow = .importExport
        }
        .onReceive(NotificationCenter.default.publisher(for: .feedFlowOpenSettings)) { _ in
            sheetToShow = .settings
        }
    }
}

// MARK: - HomeContent Toolbar Extension
private extension HomeContent {
    var feedListBaseView: some View {
        FeedListView(
            loadingState: loadingState,
            feedState: feedState,
            isSwitchingFeed: isSwitchingFeed,
            switchId: switchId,
            showsSwitchSpinner: switchLoadingPhase == .spinner,
            showLoading: showLoading,
            keepsLoadingHeaderSpace: keepsLoadingHeaderSpace,
            currentFeedFilter: currentFeedFilter,
            columnVisibility: columnVisibility,
            feedFontSizes: feedFontSizes,
            swipeActions: swipeActions,
            feedLayout: feedLayout,
            isGridLayoutEnabled: isGridLayoutEnabled,
            feedItemDisplaySettings: feedItemDisplaySettings,
            nextFeedPreviewState: nextFeedPreviewState,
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
                proxy.scrollTo(feedState.first?.id)
                indexHolder.clear()
            }
            .onAppear { isOnScreen = true }
            .onDisappear { isOnScreen = false }
            // Keyed on the list size too: the reader can load more pages while Home is hidden, and the
            // request may arrive before that page does, so a missing article waits for the next list.
            .onChange(of: articleRevealKey, initial: true) {
                guard isOnScreen, let request = articleReveal, request.source == .timeline,
                      feedState.contains(where: { $0.id == request.articleId }) else { return }
                if !indexHolder.isVisible(id: request.articleId) {
                    withAnimation {
                        proxy.scrollTo(request.articleId, anchor: .top)
                    }
                }
                onArticleRevealed(request)
            }
            .onChange(of: showSettings) {
                sheetToShow = .settings
            }
            .navigationBarTitleDisplayMode(.inline)
            .navigationBarBackButtonHidden(isCompactPhone)
            .toolbar(removing: isCompactPhone ? .sidebarToggle : nil)
            // The last scroll position survives the empty view, so an empty list never shows the button.
            .showsScrollToTop(isVisible: indexHolder.isAwayFromTop && !feedState.isEmpty, onScrollToTop: {
                withAnimation {
                    proxy.scrollTo(feedState.first?.id)
                }
            })
            .overlay(alignment: .top) {
                if showNewArticlesPill {
                    NewArticlesPillView(count: pendingNewArticlesCount) {
                        withAnimation(.default, completionCriteria: .logicallyComplete) {
                            proxy.scrollTo(feedState.first?.id)
                            indexHolder.clear()
                        } completion: {
                            onShowNewArticlesClick()
                        }
                    }
                    .padding(.top, Spacing.small)
                    .transition(.move(edge: .top).combined(with: .opacity))
                }
            }
            .animation(.easeInOut(duration: 0.3), value: showNewArticlesPill)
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

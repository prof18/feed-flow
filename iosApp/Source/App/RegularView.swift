//
//  RegularView.swift
//  FeedFlow
//
//  Created by Marco Gomiero on 21/10/23.
//  Copyright © 2023 FeedFlow. All rights reserved.
//

import FeedFlowKit
import Foundation
import Reader
import SwiftUI

struct RegularView: View {
    @Environment(AppState.self)
    private var appState
    @Environment(BrowserSelector.self)
    private var browserSelector
    @Environment(AudioPlaybackController.self)
    private var audioPlayback
    @Environment(\.openURL)
    private var openURL
    @Environment(\.horizontalSizeClass)
    private var horizontalSizeClass

    @Binding var selectedSidebarItem: SidebarSelection?

    @State private var expandedCategoryIds: Set<String> = []
    @State private var navDrawerState: NavDrawerState = .init(
        timeline: [],
        read: [],
        bookmarks: [],
        categories: [],
        pinnedFeedSources: [],
        feedSourcesWithoutCategory: [],
        feedSourcesByCategory: [:],
        uncategorizedPosition: 0
    )
    @State private var scrollUpTrigger = false
    @State private var showSettings = false
    @State private var showSidebarSettingsSheet = false
    @State private var addFeedSheet: AddFeedSheetRequest?
    @State private var showImportExportSheet = false
    @State private var showMarkAllReadDialog = false
    @State private var showDeleteOldArticlesDialog = false

    @State private var indexHolder: HomeListIndexHolder
    let homeViewModel: HomeViewModel
    let readerModeViewModel: ReaderModeViewModel
    let onOpenAudioEpisode: (AudioEpisode) -> Void

    @State private var feedSourceToEdit: EditFeedSheetItem?
    // Starts at the Timeline, then follows whichever filter is shown.
    @State private var currentFeedFilter = FeedFilter.Timeline() as FeedFilter
    @State private var columnVisibility: NavigationSplitViewVisibility
    @State private var preferredCompactColumn: NavigationSplitViewColumn = .detail

    @State private var showFeedOperationDialog = false
    @State private var feedOperationLoadingMessage: String?

    init(
        selectedSidebarItem: Binding<SidebarSelection?>,
        homeViewModel: HomeViewModel,
        readerModeViewModel: ReaderModeViewModel,
        onOpenAudioEpisode: @escaping (AudioEpisode) -> Void
    ) {
        _selectedSidebarItem = selectedSidebarItem
        _indexHolder = State(initialValue: HomeListIndexHolder(homeViewModel: homeViewModel))
        _columnVisibility = State(initialValue: Self.savedColumnVisibility(homeViewModel: homeViewModel))
        self.homeViewModel = homeViewModel
        self.readerModeViewModel = readerModeViewModel
        self.onOpenAudioEpisode = onOpenAudioEpisode
    }

    /// Split out of `body` so the compiler can type-check each part in time.
    private var splitView: some View {
        NavigationSplitView(
            columnVisibility: $columnVisibility,
            preferredCompactColumn: $preferredCompactColumn
        ) {
            SidebarDrawer(
                selectedSidebarItem: $selectedSidebarItem,
                navDrawerState: navDrawerState,
                expandedCategoryIds: expandedCategoryIds,
                isCompactPhone: horizontalSizeClass == .compact,
                onFeedFilterSelected: { feedFilter in
                    indexHolder.clear()
                    scrollUpTrigger.toggle()
                    appState.regularNavigationPath = NavigationPath()
                    preferredCompactColumn = .detail
                    homeViewModel.onFeedFilterSelected(selectedFeedFilter: feedFilter)
                },
                onShowSettingsClick: {
                    showSidebarSettingsSheet.toggle()
                },
                onAddFeedClick: {
                    addFeedSheet = AddFeedSheetRequest(initialUrl: nil)
                },
                onImportExportClick: {
                    showImportExportSheet.toggle()
                },
                onEditFeedClick: { feedSource in
                    feedSourceToEdit = EditFeedSheetItem(feedSource: feedSource)
                },
                onDeleteFeedClick: { feedSource in
                    homeViewModel.deleteFeedSource(feedSource: feedSource)
                },
                onPinFeedClick: { feedSource in
                    homeViewModel.toggleFeedPin(feedSource: feedSource)
                },
                onMarkAllReadForFeedSource: { feedSource in
                    homeViewModel.markAllReadForFeedSource(feedSource: feedSource)
                },
                onMarkAllReadForCategory: { category in
                    homeViewModel.markAllReadForCategory(category: category)
                },
                onMarkAllReadForUncategorized: {
                    homeViewModel.markAllRead(feedFilter: FeedFilter.Uncategorized())
                },
                onToggleCategory: { categoryId in
                    homeViewModel.toggleDrawerCategory(categoryId: categoryId)
                },
                onDeleteAllFeedsInCategory: { categoryId in
                    homeViewModel.deleteAllFeedsInCategory(categoryId: CategoryId(value: categoryId))
                },
                onDeleteCategory: { categoryId in
                    homeViewModel.deleteCategory(categoryId: CategoryId(value: categoryId))
                },
                onUpdateCategoryName: { categoryId, categoryName in
                    homeViewModel.updateCategoryName(
                        categoryId: CategoryId(value: categoryId),
                        newName: CategoryName(name: categoryName)
                    )
                },
                validateCategoryName: { categoryId, categoryName in
                    homeViewModel.validateCategoryName(
                        categoryId: CategoryId(value: categoryId),
                        newName: categoryName
                    )
                },
                onReorderPinnedFeedSources: { feedSources in
                    homeViewModel.reorderPinnedFeedSources(feedSources: feedSources)
                },
                onReorderCategories: { categoryWrappers in
                    homeViewModel.reorderCategories(categoryWrappers: categoryWrappers)
                },
                onReorderFeedSources: { feedSources in
                    homeViewModel.reorderFeedSources(feedSources: feedSources)
                }
            )
            .modifier(NowPlayingAccessoryModifier(
                isEnabled: horizontalSizeClass == .compact,
                onOpenEpisode: onOpenAudioEpisode
            ))
            .environment(appState)
            .environment(browserSelector)
            .environment(audioPlayback)
            .navigationBarTitleDisplayMode(.inline)
        } detail: {
            @Bindable var appState = appState
            NavigationStack(path: $appState.regularNavigationPath) {
                HomeScreen(
                    toggleListScroll: $scrollUpTrigger,
                    showSettings: $showSettings,
                    columnVisibility: $columnVisibility,
                    homeViewModel: homeViewModel,
                    readerModeViewModel: readerModeViewModel,
                    onReaderModeNavigate: nil,
                    openDrawer: {
                        columnVisibility = .all
                        preferredCompactColumn = .sidebar
                    },
                    onSidebarSelectionChanged: { feedFilter in
                        selectedSidebarItem = sidebarSelection(from: feedFilter)
                    }
                )
                .modifier(NowPlayingAccessoryModifier(onOpenEpisode: onOpenAudioEpisode))
                .environment(indexHolder)
                .environment(appState)
                .environment(browserSelector)
                .environment(audioPlayback)
                .navigationDestination(for: CommonViewRoute.self) { route in
                    commonDestination(route)
                }
            }
            .navigationBarTitleDisplayMode(.inline)
        }
        .navigationSplitViewStyle(.balanced)
        .onChange(of: horizontalSizeClass) { oldSizeClass, newSizeClass in
            if oldSizeClass == .regular, newSizeClass == .compact {
                preferredCompactColumn = .detail
            } else if oldSizeClass == .compact, newSizeClass == .regular {
                // The compact layout (a folded Duo) resets the split view, so bring back the saved choice.
                columnVisibility = Self.savedColumnVisibility(homeViewModel: homeViewModel)
            }
        }
        .onChange(of: columnVisibility) { _, visibility in
            guard horizontalSizeClass != .compact else { return }
            if visibility == .detailOnly {
                homeViewModel.setLargeScreenSidebarVisible(value: false)
            } else if visibility == .all || visibility == .doubleColumn {
                homeViewModel.setLargeScreenSidebarVisible(value: true)
            }
        }
        .background(Color(.systemGroupedBackground))
        .loadingDialog(isLoading: showFeedOperationDialog, message: feedOperationLoadingMessage)
    }

    var body: some View {
        splitView
            .task {
                for await state in homeViewModel.feedOperationState {
                    switch onEnum(of: state) {
                    case .none:
                        self.feedOperationLoadingMessage = nil
                        self.showFeedOperationDialog = false
                    case .deleting:
                        self.feedOperationLoadingMessage = feedFlowStrings.deletingFeedDialogTitle
                        self.showFeedOperationDialog = true
                    case .markingAllRead:
                        self.feedOperationLoadingMessage = feedFlowStrings.markingAllReadDialogTitle
                        self.showFeedOperationDialog = true
                    }
                }
            }
            .sheet(item: $addFeedSheet) { request in
                NavigationStack {
                    AddFeedScreen(showCloseButton: true, initialUrl: request.initialUrl)
                }
                .environment(appState)
                .environment(browserSelector)
                .toggleStyle(BlueToggleStyle())
                .showsMenuScreen(.addFeed, in: appState)
                .snackbarPresentationSurface(in: appState)
            }
            .modifier(AddFeedLinkPresenter(addFeedSheet: $addFeedSheet, closeOtherSheets: closeSheetsForAddFeedLink))
            .sheet(isPresented: $showSidebarSettingsSheet) {
                SettingsScreen(
                    fetchFeeds: { homeViewModel.getNewFeeds(isFirstLaunch: false, forceRefresh: false) }
                )
                .environment(appState)
                .environment(browserSelector)
                .preferredColorScheme(appState.colorScheme)
                .showsMenuScreen(.settings, in: appState)
                .snackbarPresentationSurface(in: appState)
            }
            .sheet(isPresented: $showImportExportSheet) {
                NavigationStack {
                    ImportExportScreen(
                        showCloseButton: true,
                        fetchFeeds: { homeViewModel.getNewFeeds(isFirstLaunch: false, forceRefresh: false) }
                    )
                }
                .environment(appState)
                .showsMenuScreen(.importExport, in: appState)
                .snackbarPresentationSurface(in: appState)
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
            .modifier(bulkActionDialogs)
            .onChange(of: appState.menuRequest) { _, request in
                if let request {
                    perform(request.action)
                }
            }
            .onChange(of: appState.pendingBrowserURL) { _, newURL in
                if let url = newURL {
                    appState.pendingBrowserURL = nil
                    // The browser is pushed on the main stack, so a settings sheet would cover it.
                    showSettings = false
                    showSidebarSettingsSheet = false
                    appState.regularNavigationPath.append(CommonViewRoute.inAppBrowser(url: url))
                }
            }
            .onChange(of: appState.pendingExternalURL) { _, newURL in
                if let url = newURL {
                    appState.pendingExternalURL = nil
                    openURL(url)
                }
            }
            .onChange(of: appState.regularNavigationPath.count) { _, newCount in
                if newCount > 0 {
                    preferredCompactColumn = .detail
                }
            }
            .task {
                for await filter in homeViewModel.currentFeedFilter {
                    currentFeedFilter = filter
                    appState.selectedFeedSource = (filter as? FeedFilter.Source)?.feedSource
                }
            }
            .task {
                for await state in homeViewModel.navDrawerState {
                    self.navDrawerState = state
                }
            }
            .task {
                for await categoryIds in homeViewModel.expandedDrawerCategoryIds {
                    self.expandedCategoryIds = categoryIds
                }
            }
            .onReceive(NotificationCenter.default.publisher(
                for: .didReceiveNotificationDeepLink,
                object: appState.widgetLinks.dismissalSender
            )) { _ in
                addFeedSheet = nil
                feedSourceToEdit = nil
                showSettings = false
                showSidebarSettingsSheet = false
                preferredCompactColumn = .detail
            }
    }
}

private extension RegularView {
    func commonDestination(_ route: CommonViewRoute) -> some View {
        Group {
            switch route {
            case .readerMode:
                ReaderModeScreen(
                    viewModel: readerModeViewModel,
                    onInAppBrowserClick: nil
                )

            case .search:
                SearchScreen(
                    readerModeViewModel: readerModeViewModel,
                    onReaderModeNavigate: nil
                )

            case .accounts:
                AccountsScreen()

            case let .backupAccount(account):
                switch account {
                case .dropbox:
                    DropboxSyncScreen()
                case .googleDrive:
                    GoogleDriveSyncScreen()
                case .icloud:
                    ICloudSyncScreen()
                default:
                    AccountsScreen()
                }

            case let .deepLinkFeed(feedId):
                DeepLinkFeedScreen(feedId: feedId, readerModeViewModel: readerModeViewModel)

            case let .inAppBrowser(url):
                SFSafariView(url: url)
                    .ignoresSafeArea()
                    .navigationBarBackButtonHidden(true)
                    // The sidebar button would cover the close button of Safari.
                    .toolbar(.hidden, for: .navigationBar)
            }
        }
        .modifier(NowPlayingAccessoryModifier(route: route, onOpenEpisode: onOpenAudioEpisode))
        .environment(appState)
        .environment(browserSelector)
        .environment(audioPlayback)
    }

    func sidebarSelection(from filter: FeedFilter) -> SidebarSelection? {
        if filter is FeedFilter.Timeline {
            return .timeline
        } else if filter is FeedFilter.Read {
            return .read
        } else if filter is FeedFilter.Bookmarks {
            return .bookmarks
        } else if let category = filter as? FeedFilter.Category {
            return .category(id: category.feedCategory.id)
        } else if filter is FeedFilter.Uncategorized {
            // The id the sidebar gives to the Uncategorized row.
            return .category(id: "uncategorized")
        } else if let source = filter as? FeedFilter.Source {
            return .feedSource(id: source.feedSource.id)
        }
        return nil
    }
}

private extension RegularView {
    static func savedColumnVisibility(homeViewModel: HomeViewModel) -> NavigationSplitViewVisibility {
        homeViewModel.getLargeScreenSidebarVisible().map {
            $0.boolValue ? .all : .detailOnly
        } ?? .automatic
    }
}

private extension RegularView {
    func closeSheetsForAddFeedLink() {
        showSidebarSettingsSheet = false
        showImportExportSheet = false
        feedSourceToEdit = nil
    }
}

private extension RegularView {
    var bulkActionDialogs: BulkActionDialogs {
        BulkActionDialogs(
            feedFilter: currentFeedFilter,
            showMarkAllRead: $showMarkAllReadDialog,
            showDeleteOldArticles: $showDeleteOldArticlesDialog,
            onMarkAllRead: { [homeViewModel] feedFilter in
                homeViewModel.markAllRead(feedFilter: feedFilter)
            },
            onDeleteOldArticles: { [homeViewModel] feedFilter in
                homeViewModel.deleteOldFeedItems(feedFilter: feedFilter)
            }
        )
    }

    func closeSheets(before action: MenuAction) {
        guard action.opensScreen else { return }
        showSidebarSettingsSheet = false
        showImportExportSheet = false
        addFeedSheet = nil
        feedSourceToEdit = nil
    }

    func perform(_ action: MenuAction) {
        closeSheets(before: action)

        switch action {
        case .refresh:
            homeViewModel.refreshCurrentFilter()
        case .markAllRead:
            // Read articles have nothing left to mark, and bookmarks are never deleted as old.
            showMarkAllReadDialog = !(currentFeedFilter is FeedFilter.Read)
        case .deleteOldArticles:
            showDeleteOldArticlesDialog = !(currentFeedFilter is FeedFilter.Bookmarks)
        case .addFeed:
            addFeedSheet = AddFeedSheetRequest(initialUrl: nil)
        case .feedSettings:
            feedSourceToEdit = appState.selectedFeedSource.map(EditFeedSheetItem.init)
        case .settings:
            showSidebarSettingsSheet = true
        case .search:
            // One Search screen, whatever was open: Back always returns to the list.
            appState.regularNavigationPath = NavigationPath([CommonViewRoute.search])
            preferredCompactColumn = .detail
        case .importExport:
            showImportExportSheet = true
        case let .backupAccount(account):
            appState.navigate(route: CommonViewRoute.backupAccount(account))
        case .previousArticle, .nextArticle, .toggleBookmark, .toggleRead, .openInBrowser, .copyLink:
            break // The reader handles them.
        }
    }
}

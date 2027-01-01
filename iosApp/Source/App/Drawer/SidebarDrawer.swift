//
//  SidebarDrawer.swift
//  FeedFlow
//
//  Created by Marco Gomiero on 21/10/23.
//  Copyright © 2023 FeedFlow. All rights reserved.
//

import FeedFlowKit
import NukeUI
import SwiftUI

@MainActor
struct SidebarDrawer: View {
    @Environment(AppState.self)
    var appState

    @Environment(BrowserSelector.self)
    var browserSelector: BrowserSelector

    @Environment(\.openURL)
    var openURL

    @Binding var selectedSidebarItem: SidebarSelection?

    @StateObject private var categoryVMStoreOwner = VMStoreOwner<ChangeFeedCategoryViewModel>(
        Deps.shared.getChangeFeedCategoryViewModel()
    )

    @State private var showDeleteCategoryDialog = false
    @State private var categoryToDelete: FeedSourceCategory?
    @State private var categoryToEdit: EditCategoryRequest?
    @State private var editedCategoryName: String = ""
    @State private var showChangeCategorySheet = false
    @State private var showFeedSuggestionsSheet = false
    @State private var showDeleteFeedDialog = false
    @State private var feedToDelete: FeedSource?
    @State private var showDeleteAllFeedsDialog = false
    @State private var categoryToDeleteAllFeeds: FeedSourceCategory?
    @State private var pendingMarkAllReadFilter: FeedFilter?

    let navDrawerState: NavDrawerState
    let expandedCategoryIds: Set<String>
    // The sidebar column reports a compact size class even when the split view shows it next to the detail,
    // so the caller passes the split view's own layout.
    let isCompactPhone: Bool
    let onFeedFilterSelected: (FeedFilter) -> Void
    let onShowSettingsClick: () -> Void
    let onAddFeedClick: () -> Void
    let onImportExportClick: () -> Void
    let onEditFeedClick: (FeedSource) -> Void
    let onDeleteFeedClick: (FeedSource) -> Void
    let onPinFeedClick: (FeedSource) -> Void
    let onMarkAllReadForFeedSource: (FeedSource) -> Void
    let onMarkAllReadForCategory: (FeedSourceCategory) -> Void
    let onMarkAllReadForUncategorized: () -> Void
    let onToggleCategory: (String) -> Void
    let onDeleteAllFeedsInCategory: (String) -> Void
    let onDeleteCategory: (String) -> Void
    let onUpdateCategoryName: (String, String) -> Void
    let validateCategoryName: (String, CategoryName) -> CategoryNameValidationResult
    let onReorderPinnedFeedSources: ([FeedSource]) -> Void
    let onReorderCategories: ([DrawerItem.DrawerFeedSource.DrawerFeedSourceFeedSourceCategoryWrapper]) -> Void
    let onReorderFeedSources: ([FeedSource]) -> Void

    private var styledList: some View {
        sidebarList
            .listStyle(.sidebar)
            .scrollContentBackground(.hidden)
            .background(Color.sidebarBackground)
    }

    private var sidebarList: some View {
        List {
            Section(feedFlowStrings.drawerTitleLibrary) {
                TimelineSection(
                    timeline: navDrawerState.timeline,
                    onSelect: { self.selectedSidebarItem = .timeline },
                    onFeedFilterSelected: self.onFeedFilterSelected
                )
                .modifier(SidebarRowSelectionModifier(
                    isSelected: selectedSidebarItem == .timeline,
                    isCompact: isCompactPhone
                ))

                ReadSection(
                    read: navDrawerState.read,
                    onSelect: { self.selectedSidebarItem = .read },
                    onFeedFilterSelected: self.onFeedFilterSelected
                )
                .modifier(SidebarRowSelectionModifier(
                    isSelected: selectedSidebarItem == .read,
                    isCompact: isCompactPhone
                ))

                BookmarksSection(
                    bookmarks: navDrawerState.bookmarks,
                    onSelect: { self.selectedSidebarItem = .bookmarks },
                    onFeedFilterSelected: self.onFeedFilterSelected
                )
                .modifier(SidebarRowSelectionModifier(
                    isSelected: selectedSidebarItem == .bookmarks,
                    isCompact: isCompactPhone
                ))
            }

            if !navDrawerState.pinnedFeedSources.isEmpty {
                Section(feedFlowStrings.drawerTitlePinnedFeeds) {
                    pinnedFeedSourcesContent
                }
            }

            if !navDrawerState.feedSourcesByCategory.isEmpty ||
                !navDrawerState.feedSourcesWithoutCategory.isEmpty ||
                !navDrawerState.categories.isEmpty {
                Section(feedFlowStrings.feedsTitle) {
                    feedSourcesContent
                }
            }
        }
    }

    var body: some View {
        styledList
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button(
                        action: onShowSettingsClick,
                        label: { Label(feedFlowStrings.settingsTitle, systemImage: "gear") }
                    )
                    .accessibilityIdentifier(DrawerAccessibilityIdentifiers.settingsButton)
                }

                ToolbarItem(placement: .primaryAction) {
                    Menu(
                        content: {
                            Button(
                                action: onAddFeedClick,
                                label: { Label(feedFlowStrings.addFeed, systemImage: "plus.circle") }
                            )
                            Button(
                                action: { showFeedSuggestionsSheet = true },
                                label: { Label(feedFlowStrings.feedSuggestionsTitle, systemImage: "lightbulb") }
                            )
                            .accessibilityIdentifier(FeedSuggestionsIds.drawerItem)
                            Button(
                                action: onImportExportClick,
                                label: { Label(feedFlowStrings.importFeedButton, systemImage: "square.and.arrow.down") }
                            )
                        },
                        label: { Label(feedFlowStrings.addFeed, systemImage: "plus") }
                    )
                    .accessibilityIdentifier(FeedSuggestionsIds.menuButton)
                }
            }
            .confirmationDialog(
                title: pendingMarkAllReadFilter.map {
                    BulkActionConfirmationsKt.markAllReadConfirmationTitle(feedFlowStrings, feedFilter: $0)
                } ?? "",
                message: feedFlowStrings.markAllReadConfirmationMessage,
                confirmLabel: feedFlowStrings.menuMarkAsRead,
                isPresented: Binding(
                    get: { pendingMarkAllReadFilter != nil },
                    set: { isPresented in
                        if !isPresented {
                            pendingMarkAllReadFilter = nil
                        }
                    }
                ),
                onConfirm: { [pendingMarkAllReadFilter] in
                    confirmMarkAllRead(pendingMarkAllReadFilter)
                }
            )
            .background(
                DeleteCategoryDialog(
                    isPresented: $showDeleteCategoryDialog,
                    categoryToDelete: $categoryToDelete,
                    onDelete: onDeleteCategory
                )
            )
            .background(
                DeleteFeedSourceDialog(
                    isPresented: $showDeleteFeedDialog,
                    feedToDelete: $feedToDelete,
                    onDelete: onDeleteFeedClick
                )
            )
            .background(
                DeleteAllFeedsInCategoryDialog(
                    isPresented: $showDeleteAllFeedsDialog,
                    categoryToDeleteAllFeeds: $categoryToDeleteAllFeeds,
                    onDeleteAllFeeds: onDeleteAllFeedsInCategory
                )
            )
            .background(
                EditCategoryDialog(
                    categoryToEdit: $categoryToEdit,
                    editedCategoryName: $editedCategoryName,
                    validateCategoryName: validateCategoryName,
                    onSave: onUpdateCategoryName
                )
            )
            .sheet(isPresented: $showFeedSuggestionsSheet) {
                FeedSuggestionsScreen()
                    .snackbarPresentationSurface(in: appState)
            }
            .onChange(of: appState.addFeedLinkRevision) {
                closeSheets()
            }
            .onScreenMenuRequest(of: appState) {
                closeSheets()
            }
            .sheet(isPresented: $showChangeCategorySheet) {
                EditCategorySheetForChangeCategory(
                    viewModel: categoryVMStoreOwner.instance,
                    onSave: {
                        categoryVMStoreOwner.instance.saveCategory()
                    }
                )
                .snackbarPresentationSurface(in: appState)
            }
            .task {
                for await _ in categoryVMStoreOwner.instance.categoryChangedState {
                    showChangeCategorySheet = false
                }
            }
    }

    func requestCategoryChange(for feedSource: FeedSource) {
        categoryVMStoreOwner.instance.loadFeedSource(feedSource: feedSource)
        showChangeCategorySheet = true
    }

    func requestMarkAllRead(_ feedFilter: FeedFilter) {
        pendingMarkAllReadFilter = feedFilter
    }

    private func confirmMarkAllRead(_ feedFilter: FeedFilter?) {
        if let source = feedFilter as? FeedFilter.Source {
            onMarkAllReadForFeedSource(source.feedSource)
        } else if let category = feedFilter as? FeedFilter.Category {
            onMarkAllReadForCategory(category.feedCategory)
        } else if feedFilter is FeedFilter.Uncategorized {
            onMarkAllReadForUncategorized()
        }
    }

    func requestFeedDeletion(_ feedSource: FeedSource) {
        feedToDelete = feedSource
        showDeleteFeedDialog = true
    }

    func closeSheets() {
        showFeedSuggestionsSheet = false
        showChangeCategorySheet = false
        categoryToEdit = nil
    }

    func isCategoryExpanded(_ categoryId: String) -> Bool {
        expandedCategoryIds.contains(categoryId)
    }

    func requestCategoryEdit(_ category: FeedSourceCategory) {
        editedCategoryName = category.title
        categoryToEdit = EditCategoryRequest(id: category.id)
    }

    func requestAllFeedsDeletion(in category: FeedSourceCategory) {
        categoryToDeleteAllFeeds = category
        showDeleteAllFeedsDialog = true
    }

    func requestCategoryDeletion(_ category: FeedSourceCategory) {
        categoryToDelete = category
        showDeleteCategoryDialog = true
    }

    func toggleCategoryExpansion(for categoryId: String) {
        onToggleCategory(categoryId)
    }
}

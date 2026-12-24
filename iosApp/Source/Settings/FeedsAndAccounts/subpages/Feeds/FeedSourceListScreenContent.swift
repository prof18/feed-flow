//
//  FeedSourceListScreenContent.swift
//  FeedFlow
//
//  Created by Marco Gomiero on 16/01/24.
//  Copyright © 2024. All rights reserved.
//

import FeedFlowKit
import SwiftUI

@MainActor
struct FeedSourceListScreenContent: View {
    @Environment(AppState.self)
    private var appState
    @Environment(BrowserSelector.self)
    private var browserSelector

    @State private var showDeleteAllFeedsDialog = false
    @State private var feedSourcesToDelete: [FeedSource]?
    @State private var categoryNameToDeleteAll: String?

    @State private var showDeleteFeedDialog = false
    @State private var feedToDelete: FeedSource?
    @State private var loadingPhase: DelayedLoadingPhase = .pending

    @State private var showDeleteCategoryDialog = false
    @State private var categoryToDelete: FeedSourceCategory?
    @State private var categoryToEdit: EditCategoryRequest?
    @State private var editedCategoryName = ""

    let feedState: FeedSourceListState
    let recoveryStates: [String: FeedSourceRecoveryUiState]
    let verificationAvailable: Bool

    let deleteFeedSource: (FeedSource) -> Void
    let renameFeedSource: (FeedSource, String) -> Void
    let pinFeedSource: (FeedSource) -> Void
    let changeFeedCategory: (FeedSource) -> Void
    let deleteAllFeedsInCategory: ([FeedSource]) -> Void
    let renameCategory: (String, String) -> Void
    let validateCategoryName: (String, CategoryName) -> CategoryNameValidationResult
    let deleteCategory: (String) -> Void
    let onReorderCategories: ([FeedSourceState]) -> Void
    let onReorderFeedSources: ([FeedSource]) -> Void
    let onClearVerification: (FeedSource) -> Void
    let onVerifyWebsite: (FeedSource) -> Void

    var body: some View {
        VStack {
            switch loadingPhase {
            case .pending:
                EmptyView()
            case .spinner:
                ProgressView()
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            case .ready:
                if feedState.isEmpty() {
                    emptyView
                } else {
                    feedSourcesList
                }
            }
            Spacer()
        }
        .delayedLoadingPhase(isLoading: feedState.isLoading, phase: $loadingPhase)
        .accessibilityIdentifier(FeedSourceListAccessibilityIdentifiers.screen)
        .scrollContentBackground(.hidden)
        .background(Color.secondaryBackgroundColor)
        .navigationTitle(Text(feedFlowStrings.feedsTitle))
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                NavigationLink {
                    AddFeedScreen()
                        .environment(appState)
                        .environment(browserSelector)
                } label: {
                    Image(systemName: "plus")
                        .foregroundStyle(.primary)
                }
                .accessibilityLabel(feedFlowStrings.addFeed)
            }
        }
    }

    private var emptyView: some View {
        VStack {
            Spacer()

            Text(feedFlowStrings.noFeedsFoundMessage)
                .font(.body)

            NavigationLink {
                AddFeedScreen()
                    .environment(appState)
                    .environment(browserSelector)
            } label: {
                Text(feedFlowStrings.addFeed)
                    .frame(maxWidth: .infinity)
            }
            .buttonStyle(.bordered)
            .padding(.top, Spacing.regular)
            .padding(.horizontal, Spacing.medium)

            Spacer()
        }
        .frame(maxWidth: Spacing.emptyStateMaxWidth, maxHeight: .infinity)
        .frame(maxWidth: .infinity)
    }

    private var feedSourcesList: some View {
        List {
            feedSourcesWithoutCategorySection

            ForEach(feedState.feedSourcesWithCategory, id: \.self.categoryId) { feedSourceState in
                feedSourceCategoryDisclosure(feedSourceState)
            }
            .onMove(
                perform: categoriesMoveAction(Array(feedState.feedSourcesWithCategory))
            )
        }
        .alert(
            feedFlowStrings.deleteAllFeedsInNamedCategoryTitle(categoryNameToDeleteAll ?? ""),
            isPresented: $showDeleteAllFeedsDialog
        ) {
            Button(feedFlowStrings.cancelButton, role: .cancel) {
                feedSourcesToDelete = nil
                categoryNameToDeleteAll = nil
            }
            Button(feedFlowStrings.deleteFeed, role: .destructive) {
                if let feedSources = feedSourcesToDelete {
                    deleteAllFeedsInCategory(feedSources)
                }
                feedSourcesToDelete = nil
                categoryNameToDeleteAll = nil
            }
        } message: {
            Text(feedFlowStrings.deleteAllFeedsConfirmationMessage)
        }
        .alert(
            feedFlowStrings.deleteNamedTitle(feedToDelete?.title ?? ""),
            isPresented: $showDeleteFeedDialog
        ) {
            Button(feedFlowStrings.cancelButton, role: .cancel) {
                feedToDelete = nil
            }
            Button(feedFlowStrings.deleteFeed, role: .destructive) {
                if let feed = feedToDelete {
                    deleteFeedSource(feed)
                }
                feedToDelete = nil
            }
        } message: {
            Text(feedFlowStrings.deleteFeedConfirmationMessage)
        }
        .background(
            DeleteCategoryDialog(
                isPresented: $showDeleteCategoryDialog,
                categoryToDelete: $categoryToDelete,
                onDelete: deleteCategory
            )
        )
        .background(
            EditCategoryDialog(
                categoryToEdit: $categoryToEdit,
                editedCategoryName: $editedCategoryName,
                validateCategoryName: validateCategoryName,
                onSave: renameCategory
            )
        )
    }

    @ViewBuilder private var feedSourcesWithoutCategorySection: some View {
        if !feedState.feedSourcesWithoutCategory.isEmpty {
            Section {
                ForEach(feedState.feedSourcesWithoutCategory, id: \.self.id) { feedSource in
                    FeedSourceListItem(
                        feedSource: feedSource,
                        recoveryState: recoveryStates[feedSource.id],
                        verificationAvailable: verificationAvailable,
                        deleteFeedSource: { source in
                            feedToDelete = source
                            showDeleteFeedDialog = true
                        },
                        renameFeedSource: renameFeedSource,
                        pinFeedSource: pinFeedSource,
                        changeFeedCategory: changeFeedCategory,
                        clearVerification: onClearVerification,
                        verifyWebsite: onVerifyWebsite
                    )
                    .id(feedSource.id)
                    .listRowInsets(EdgeInsets())
                }
                .onMove(
                    perform: feedSourcesMoveAction(Array(feedState.feedSourcesWithoutCategory))
                )
            } header: {
                Text(feedFlowStrings.noCategory)
                    .contextMenu {
                        Button(role: .destructive) {
                            feedSourcesToDelete = Array(feedState.feedSourcesWithoutCategory)
                            categoryNameToDeleteAll = feedFlowStrings.noCategory
                            showDeleteAllFeedsDialog = true
                        } label: {
                            Label(
                                feedFlowStrings.deleteAllFeedsInCategory,
                                systemImage: "trash"
                            )
                        }
                    }
            }
        }
    }

    private func feedSourceCategoryDisclosure(_ feedSourceState: FeedSourceState) -> some View {
        DisclosureGroup(
            content: {
                categoryFeedSourceRows(feedSourceState)
            },
            label: {
                categoryDisclosureLabel(feedSourceState)
            }
        )
        .accessibilityIdentifier(
            FeedSourceListAccessibilityIdentifiers.category(feedSourceState.categoryId?.value)
        )
        .listRowInsets(
            EdgeInsets(
                top: .zero,
                leading: .zero,
                bottom: .zero,
                trailing: Spacing.regular
            )
        )
    }

    private func categoryFeedSourceRows(_ feedSourceState: FeedSourceState) -> some View {
        ForEach(feedSourceState.feedSources, id: \.id) { feedSource in
            feedSourceListItem(feedSource)
        }
        .onMove(
            perform: feedSourcesMoveAction(Array(feedSourceState.feedSources))
        )
    }

    private func feedSourceListItem(_ feedSource: FeedSource) -> some View {
        FeedSourceListItem(
            feedSource: feedSource,
            recoveryState: recoveryStates[feedSource.id],
            verificationAvailable: verificationAvailable,
            deleteFeedSource: { source in
                feedToDelete = source
                showDeleteFeedDialog = true
            },
            renameFeedSource: renameFeedSource,
            pinFeedSource: pinFeedSource,
            changeFeedCategory: changeFeedCategory,
            clearVerification: onClearVerification,
            verifyWebsite: onVerifyWebsite
        )
        .id(feedSource.id)
    }

    private func categoryDisclosureLabel(_ feedSourceState: FeedSourceState) -> some View {
        Text(feedSourceState.categoryName ?? feedFlowStrings.noCategory)
            .font(.system(size: 16))
            .foregroundStyle(Color(UIColor.label))
            .padding(Spacing.regular)
            .contextMenu {
                categoryContextMenu(feedSourceState)
            }
    }

    @ViewBuilder
    private func categoryContextMenu(_ feedSourceState: FeedSourceState) -> some View {
        if let categoryId = feedSourceState.categoryId?.value {
            Button {
                editedCategoryName = feedSourceState.categoryName ?? ""
                categoryToEdit = EditCategoryRequest(id: categoryId)
            } label: {
                Label(feedFlowStrings.renameCategory, systemImage: "pencil")
            }
            .accessibilityIdentifier(FeedSourceListAccessibilityIdentifiers.categoryMenuRename)

            Button(role: .destructive) {
                categoryToDelete = FeedSourceCategory(
                    id: categoryId,
                    title: feedSourceState.categoryName ?? "",
                    position: 0
                )
                showDeleteCategoryDialog = true
            } label: {
                Label(feedFlowStrings.deleteCategory, systemImage: "folder.badge.minus")
            }
            .accessibilityIdentifier(FeedSourceListAccessibilityIdentifiers.categoryMenuDeleteCategory)

            Divider()
        }

        Button(role: .destructive) {
            feedSourcesToDelete = Array(feedSourceState.feedSources)
            categoryNameToDeleteAll = feedSourceState.categoryName ?? feedFlowStrings.noCategory
            showDeleteAllFeedsDialog = true
        } label: {
            Label(
                feedFlowStrings.deleteAllFeedsInCategory,
                systemImage: "trash"
            )
        }
        .accessibilityIdentifier(FeedSourceListAccessibilityIdentifiers.categoryMenuDeleteAllFeeds)
    }

    private func feedSourcesMoveAction(_ feedSources: [FeedSource]) -> ((IndexSet, Int) -> Void)? {
        guard feedSources.count > 1 else { return nil }
        return { source, destination in
            var reorderedFeedSources = feedSources
            reorderedFeedSources.move(fromOffsets: source, toOffset: destination)
            onReorderFeedSources(reorderedFeedSources)
        }
    }

    private func categoriesMoveAction(_ categories: [FeedSourceState]) -> ((IndexSet, Int) -> Void)? {
        guard categories.count > 1 else { return nil }
        return { source, destination in
            var reorderedCategories = categories
            reorderedCategories.move(fromOffsets: source, toOffset: destination)
            onReorderCategories(reorderedCategories)
        }
    }
}

//
//  FeedSourceListScreen.swift
//  FeedFlow
//
//  Created by Marco Gomiero on 01/04/23.
//  Copyright © 2023 FeedFlow. All rights reserved.
//

import FeedFlowKit
import SwiftUI

struct FeedSourceListScreen: View {
    @StateObject private var vmStoreOwner = VMStoreOwner<FeedSourceListViewModel>(
        Deps.shared.getFeedSourceListViewModel()
    )

    @StateObject private var categoryVMStoreOwner = VMStoreOwner<ChangeFeedCategoryViewModel>(
        Deps.shared.getChangeFeedCategoryViewModel()
    )

    @Environment(AppState.self)
    private var appState

    @State private var feedState: FeedSourceListState = .init(
        feedSourcesWithoutCategory: [],
        feedSourcesWithCategory: [],
        isLoading: true
    )
    @State private var recoveryStates: [String: FeedSourceRecoveryUiState] = [:]

    @State private var showFeedOperationDialog = false
    @State private var feedOperationLoadingMessage: String?
    @State private var showChangeCategorySheet = false

    var body: some View {
        FeedSourceListScreenContent(
            feedState: feedState,
            recoveryStates: recoveryStates,
            verificationAvailable: vmStoreOwner.instance.verificationAvailable,
            deleteFeedSource: { feedSource in
                vmStoreOwner.instance.deleteFeedSource(feedSource: feedSource)
            },
            renameFeedSource: { feedSource, newName in
                vmStoreOwner.instance.updateFeedName(feedSource: feedSource, newName: newName)
            },
            pinFeedSource: { feedSource in
                vmStoreOwner.instance.toggleFeedPin(feedSource: feedSource)
            },
            changeFeedCategory: { feedSource in
                categoryVMStoreOwner.instance.loadFeedSource(feedSource: feedSource)
                showChangeCategorySheet = true
            },
            deleteAllFeedsInCategory: { feedSources in
                vmStoreOwner.instance.deleteAllFeedsInCategory(feedSources: feedSources)
            },
            renameCategory: { categoryId, newName in
                vmStoreOwner.instance.updateCategoryName(
                    categoryId: CategoryId(value: categoryId),
                    newName: CategoryName(name: newName)
                )
            },
            validateCategoryName: { categoryId, newName in
                vmStoreOwner.instance.validateCategoryName(
                    categoryId: CategoryId(value: categoryId),
                    newName: newName
                )
            },
            deleteCategory: { categoryId in
                vmStoreOwner.instance.deleteCategory(categoryId: CategoryId(value: categoryId))
            },
            onReorderCategories: { categories in
                vmStoreOwner.instance.reorderCategories(categories: categories)
            },
            onReorderFeedSources: { feedSources in
                vmStoreOwner.instance.reorderFeedSources(feedSources: feedSources)
            },
            onClearVerification: { source in
                vmStoreOwner.instance.clearWebsiteVerification(source: source)
            },
            onVerifyWebsite: { source in
                vmStoreOwner.instance.verifyWebsite(source: source)
            }
        )
        .loadingDialog(isLoading: showFeedOperationDialog, message: feedOperationLoadingMessage)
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
        .task {
            for await state in vmStoreOwner.instance.feedOperationState {
                switch onEnum(of: state) {
                case .none:
                    self.feedOperationLoadingMessage = nil
                    self.showFeedOperationDialog = false
                case .deleting:
                    self.feedOperationLoadingMessage = feedFlowStrings.deletingFeedDialogTitle
                    self.showFeedOperationDialog = true
                case .markingAllRead:
                    self.showFeedOperationDialog = false
                }
            }
        }
        .task {
            for await state in vmStoreOwner.instance.feedSourcesState {
                self.feedState = state
            }
        }
        .task {
            for await state in vmStoreOwner.instance.recoveryStates {
                self.recoveryStates = state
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

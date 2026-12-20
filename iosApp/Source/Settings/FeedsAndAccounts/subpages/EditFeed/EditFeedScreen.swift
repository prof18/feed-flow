//
//  EditFeedScreen.swift
//  FeedFlow
//
//  Created by Marco Gomiero on 20/12/24.
//  Copyright © 2024 FeedFlow. All rights reserved.
//

import FeedFlowKit
import SwiftUI

struct EditFeedScreen: View {
    @Environment(AppState.self)
    private var appState

    @Environment(\.dismiss)
    private var dismiss

    @StateObject private var vmStoreOwner = VMStoreOwner<EditFeedViewModel>(Deps.shared.getEditFeedViewModel())

    var feedSource: FeedSource

    @State private var categorySelectorObserver = CategorySelectorObserver()
    // Owned here: environment values are not re-injected into every navigation destination.
    @State private var browserSelector = BrowserSelector()

    @State private var showError = false
    @State private var errorMessage = ""
    @State private var isAddingFeed = false
    @State private var feedURL = ""
    @State private var feedName = ""
    @State private var savedFeedName = ""
    @State private var articleOpenMode = ArticleOpenMode.default
    @State private var isHidden = false
    @State private var isHideImagesEnabled = false
    @State private var showHideShortsToggle = false
    @State private var isHideShortsEnabled = false
    @State private var isKeepUnreadOnScrollEnabled = false
    @State private var isMarkReadWhenScrollingEnabled = true
    @State private var isPinned = false
    @State private var notificationPermissionDenied = false
    @State private var isNotificationEnabled = false
    @State private var hasUnsavedChanges = false
    @State private var verificationChallengeUrl: String?
    @State private var verificationExplanationUrl: String?
    @State private var verificationExplanationID = 0
    @State private var verificationTooEarly = false

    var body: some View {
        NavigationStack {
            EditFeedScreenContent(
                feedURL: $feedURL,
                feedName: $feedName,
                savedFeedName: savedFeedName,
                canEditUrl: vmStoreOwner.instance.canEditUrl(),
                showError: showError,
                errorMessage: errorMessage,
                isAddingFeed: $isAddingFeed,
                articleOpenMode: $articleOpenMode,
                articleBrowserName: browserSelector.articleBrowserId() == BrowserIds.shared.IN_APP_BROWSER
                    ? feedFlowStrings.inAppBrowser
                    : browserSelector.articleBrowserName(),
                isHidden: $isHidden,
                isHideImagesEnabled: $isHideImagesEnabled,
                showHideShortsToggle: showHideShortsToggle,
                isHideShortsEnabled: $isHideShortsEnabled,
                isKeepUnreadOnScrollEnabled: $isKeepUnreadOnScrollEnabled,
                isMarkReadWhenScrollingEnabled: isMarkReadWhenScrollingEnabled,
                isPinned: $isPinned,
                notificationPermissionDenied: notificationPermissionDenied,
                isNotificationEnabled: $isNotificationEnabled,
                categorySelectorObserver: categorySelectorObserver,
                viewModel: vmStoreOwner.instance,
                updateFeedUrlTextFieldValue: { value in
                    clearVerification()
                    vmStoreOwner.instance.updateFeedUrlTextFieldValue(feedUrlTextFieldValue: value)
                },
                updateFeedNameTextFieldValue: { value in
                    vmStoreOwner.instance.updateFeedNameTextFieldValue(feedNameTextFieldValue: value)
                },
                updateArticleOpenMode: { mode in
                    vmStoreOwner.instance.updateArticleOpenMode(articleOpenMode: mode)
                },
                onHiddenToggled: { hidden in
                    vmStoreOwner.instance.updateIsHiddenFromTimeline(isHidden: hidden)
                },
                onHideImagesToggled: { hideImages in
                    vmStoreOwner.instance.updateIsHideImagesEnabled(isHideImagesEnabled: hideImages)
                },
                onHideShortsToggled: { enabled in
                    vmStoreOwner.instance.updateHideShortsStatus(status: enabled)
                },
                onKeepUnreadOnScrollToggled: { keepUnread in
                    vmStoreOwner.instance.updateIsKeepUnreadOnScrollEnabled(isKeepUnreadOnScrollEnabled: keepUnread)
                },
                onPinnedToggled: { pinned in
                    vmStoreOwner.instance.updateIsPinned(isPinned: pinned)
                },
                onNotificationToggled: { enabled in
                    vmStoreOwner.instance.updateIsNotificationEnabled(isNotificationEnabled: enabled)
                    if enabled {
                        Task {
                            notificationPermissionDenied = await NotificationPermissionRequester.requestIfNeeded() == .denied
                        }
                    }
                },
                onOpenSettings: {
                    if let url = URL(string: UIApplication.openSettingsURLString) {
                        UIApplication.shared.open(url)
                    }
                },
                addFeed: {
                    vmStoreOwner.instance.editFeed()
                },
                updateCategoryName: { categoryId, categoryName in
                    vmStoreOwner.instance.editCategory(
                        categoryId: CategoryId(value: categoryId),
                        newName: CategoryName(name: categoryName)
                    )
                },
                onDeleteFeed: {
                    vmStoreOwner.instance.deleteFeed()
                },
                hasUnsavedChanges: hasUnsavedChanges,
                onClose: {
                    dismiss()
                }
            )
            .websiteVerificationExplanation(
                url: verificationExplanationUrl,
                identity: "\(verificationExplanationID)",
                hint: verificationTooEarly ? feedFlowStrings.feedVerificationTooEarly : nil,
                onCancel: {
                    clearVerification()
                    vmStoreOwner.instance.cancelRecovery()
                    errorMessage = feedFlowStrings.feedVerificationSkippedEdit
                    showError = true
                },
                onConfirm: {
                    clearVerification()
                    vmStoreOwner.instance.verifyWebsite()
                }
            )
            .onDisappear {
                vmStoreOwner.instance.cancelRecovery()
            }
            .onAppear {
                vmStoreOwner.instance.loadFeedToEdit(feedSource: feedSource)

                categorySelectorObserver.onCategorySelected = { categoryId in
                    vmStoreOwner.instance.onCategorySelected(categoryId: CategoryId(value: categoryId))
                }
            }
            .task {
                for await state in vmStoreOwner.instance.feedUrlState {
                    self.feedURL = state
                }
            }
            .task {
                for await state in vmStoreOwner.instance.feedNameState {
                    self.feedName = state
                }
            }
            .task {
                for await state in vmStoreOwner.instance.savedFeedTitleState {
                    self.savedFeedName = state
                }
            }
            .task {
                for await state in vmStoreOwner.instance.feedEditedState {
                    switch onEnum(of: state) {
                    case let .feedEdited(feedEditedState):
                        self.appState.snackbarQueue.append(
                            SnackbarData(
                                title: feedEditedState.shortsFilterFallback
                                    ? feedFlowStrings.hideYoutubeShortsEditFallback
                                    : feedFlowStrings.feedEditedMessage(feedEditedState.feedName),
                                subtitle: nil,
                                showBanner: true
                            )
                        )
                        self.appState.redrawAfterFeedSourceEdit.toggle()
                        clearVerification()
                        dismiss()

                    case .idle:
                        errorMessage = ""
                        showError = false
                        clearVerification()

                    case .loading:
                        clearVerification()
                        showError = false
                        errorMessage = ""

                    case let .error(error):
                        clearVerification()
                        switch onEnum(of: error) {
                        case .invalidUrl:
                            errorMessage = feedFlowStrings.invalidRssUrl

                        case .invalidTitleLink:
                            errorMessage = feedFlowStrings.missingTitleAndLink

                        case .genericError:
                            errorMessage = feedFlowStrings.editFeedGenericError

                        case let .verificationFailed(failed):
                            errorMessage = failed.reason.message

                        case let .feedAlreadyExists(existing):
                            errorMessage = feedFlowStrings.feedAlreadyExistsMessage(existing.feedName)

                        case let .fetchFailed(fetchFailure):
                            verificationChallengeUrl = fetchFailure.verificationUrl
                            verificationTooEarly = fetchFailure.verificationTooEarly
                            errorMessage = feedFlowStrings.feedFetchRefusedError
                        }

                        isAddingFeed = false
                        showError = true
                        updateVerificationPresentation()
                    }
                }
            }
            .task {
                for await required in vmStoreOwner.instance.verificationRequiredState
                    where !(required as? Bool ?? false) {
                    verificationExplanationUrl = nil
                }
            }
            .task {
                for await state in vmStoreOwner.instance.categoriesState {
                    self.categorySelectorObserver.selectedCategory = state.categories.first { $0.isSelected }
                }
            }
            .task {
                for await state in vmStoreOwner.instance.feedSourceSettingsState {
                    self.articleOpenMode = state.articleOpenMode
                    self.isHidden = state.isHiddenFromTimeline
                    self.isHideImagesEnabled = state.isHideImagesEnabled
                    self.isKeepUnreadOnScrollEnabled = state.isKeepUnreadOnScrollEnabled
                    self.isPinned = state.isPinned
                    self.isNotificationEnabled = state.isNotificationEnabled
                }
            }
            .task {
                for await state in vmStoreOwner.instance.youTubeOptionsState {
                    self.showHideShortsToggle = state.showHideShortsToggle
                    self.isHideShortsEnabled = state.hideShorts
                }
            }
            .task {
                notificationPermissionDenied = await NotificationPermissionRequester.currentStatus() == .denied
            }
            .onReceive(NotificationCenter.default.publisher(for: UIApplication.didBecomeActiveNotification)) { _ in
                Task {
                    notificationPermissionDenied = await NotificationPermissionRequester.currentStatus() == .denied
                }
            }
            .task {
                for await state in vmStoreOwner.instance.hasUnsavedChangesState {
                    self.hasUnsavedChanges = state as? Bool ?? false
                }
            }
            .task {
                for await enabled in vmStoreOwner.instance.markReadWhenScrollingEnabledState {
                    self.isMarkReadWhenScrollingEnabled = enabled as? Bool ?? true
                }
            }
            .task {
                for await _ in vmStoreOwner.instance.feedDeletedState {
                    self.appState.redrawAfterFeedSourceEdit.toggle()
                    dismiss()
                }
            }
        }
    }

    private func clearVerification() {
        verificationChallengeUrl = nil
        verificationExplanationUrl = nil
    }

    /// A challenged feed opens the verification explanation instead of the generic fetch error.
    private func updateVerificationPresentation() {
        guard verificationChallengeUrl != nil else { return }
        guard vmStoreOwner.instance.verificationAvailable else {
            errorMessage = feedFlowStrings.feedVerificationUnsupported
            return
        }
        showError = false
        errorMessage = ""
        // A prompt reopened for the same website must count as a new one to be presented.
        verificationExplanationID += 1
        verificationExplanationUrl = verificationChallengeUrl
    }
}

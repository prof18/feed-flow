//
//  FeedSourceListScreenContent.swift
//  FeedFlow
//
//  Created by Marco Gomiero on 16/01/24.
//  Copyright © 2024. All rights reserved.
//

import FeedFlowKit
import Nuke
import NukeUI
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

    let feedState: FeedSourceListState
    let recoveryStates: [String: FeedSourceRecoveryUiState]
    let verificationAvailable: Bool

    let deleteFeedSource: (FeedSource) -> Void
    let renameFeedSource: (FeedSource, String) -> Void
    let pinFeedSource: (FeedSource) -> Void
    let changeFeedCategory: (FeedSource) -> Void
    let deleteAllFeedsInCategory: ([FeedSource]) -> Void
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
                NavigationLink(destination: AddFeedScreen()
                    .environment(appState)
                    .environment(browserSelector)) {
                        Image(systemName: "plus")
                            .foregroundStyle(.primary)
                }
                .accessibilityLabel(feedFlowStrings.addFeed)
            }
        }
    }

    @ViewBuilder private var emptyView: some View {
        VStack {
            Spacer()

            Text(feedFlowStrings.noFeedsFoundMessage)
                .font(.body)

            NavigationLink(destination: AddFeedScreen()
                .environment(appState)
                .environment(browserSelector)) {
                Text(feedFlowStrings.addFeed)
                    .frame(maxWidth: .infinity)
            }
            .buttonStyle(.bordered)
            .padding(.top, Spacing.regular)
            .padding(.horizontal, Spacing.medium)

            Spacer()
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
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

    @ViewBuilder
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

    @ViewBuilder
    private func categoryFeedSourceRows(_ feedSourceState: FeedSourceState) -> some View {
        ForEach(feedSourceState.feedSources, id: \.self.id) { feedSource in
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
            }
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

@MainActor
private struct FeedSourceListItem: View {
    @Environment(AppState.self)
    private var appState
    @Environment(BrowserSelector.self)
    private var browserSelector
    @Environment(\.openURL)
    private var openURL

    let feedSource: FeedSource
    let recoveryState: FeedSourceRecoveryUiState?
    let verificationAvailable: Bool
    @State private var feedSourceTitle: String

    @State private var isRenameEnabled = false
    @State private var verificationExplanationUrl: String?

    let deleteFeedSource: (FeedSource) -> Void
    let renameFeedSource: (FeedSource, String) -> Void
    let pinFeedSource: (FeedSource) -> Void
    let changeFeedCategory: (FeedSource) -> Void
    let clearVerification: (FeedSource) -> Void
    let verifyWebsite: (FeedSource) -> Void

    @FocusState private var isTextFieldFocused: Bool

    init(
        feedSource: FeedSource,
        recoveryState: FeedSourceRecoveryUiState?,
        verificationAvailable: Bool,
        deleteFeedSource: @escaping (FeedSource) -> Void,
        renameFeedSource: @escaping (FeedSource, String) -> Void,
        pinFeedSource: @escaping (FeedSource) -> Void,
        changeFeedCategory: @escaping (FeedSource) -> Void,
        clearVerification: @escaping (FeedSource) -> Void,
        verifyWebsite: @escaping (FeedSource) -> Void
    ) {
        self.feedSource = feedSource
        self.recoveryState = recoveryState
        self.verificationAvailable = verificationAvailable
        _feedSourceTitle = State(initialValue: feedSource.title)
        self.deleteFeedSource = deleteFeedSource
        self.renameFeedSource = renameFeedSource
        self.pinFeedSource = pinFeedSource
        self.changeFeedCategory = changeFeedCategory
        self.clearVerification = clearVerification
        self.verifyWebsite = verifyWebsite
    }

    private var rowContent: some View {
        HStack {
            if feedSource.fetchFailed {
                makeFeedFailureIcon()
                    .accessibilityElement(children: .ignore)
                    .accessibilityLabel(feedFlowStrings.feedFetchFailedTooltipShort)
                    .accessibilityIdentifier(FeedSourceListAccessibilityIdentifiers.warning(feedSource.id))
            }

            if let imageUrl = feedSource.logoUrl {
                LazyImage(
                    request: ImageRequest.resized(
                        url: URL(string: imageUrl),
                        size: CGSize(width: 24, height: 24)
                    )
                ) { state in
                    if let image = state.image {
                        image
                            .resizable()
                            .scaledToFill()
                            .frame(width: 24, height: 24)
                            .cornerRadius(16)
                            .clipped()
                    } else {
                        Image(systemName: "square.stack.3d.up")
                            .accessibilityHidden(true)
                    }
                }
                .padding(.leading, feedSource.fetchFailed ? Spacing.xsmall : Spacing.regular)
            } else {
                Image(systemName: "square.stack.3d.up")
                    .accessibilityHidden(true)
                    .padding(.leading, feedSource.fetchFailed ? Spacing.xsmall : Spacing.regular)
            }

            VStack(alignment: .leading) {
                HStack(alignment: .center) {
                    Group {
                        if isRenameEnabled {
                            TextField("", text: $feedSourceTitle)
                                .focused($isTextFieldFocused, equals: true)
                                .accessibilityIdentifier(FeedSourceListAccessibilityIdentifiers.renameInput(feedSource.id))
                        } else {
                            Text(feedSource.title)
                        }
                    }
                    .font(.system(size: 16))
                    .padding(.top, Spacing.regular)
                    .padding(.bottom, 2)

                    Spacer()

                    if isRenameEnabled {
                        Button {
                            renameFeedSource(feedSource, feedSourceTitle)
                            isRenameEnabled = false
                            isTextFieldFocused = false
                        } label: {
                            Image(systemName: "checkmark.circle.fill")
                                .tint(.green)
                        }
                        .accessibilityLabel(feedFlowStrings.renameFeedSourceNameButton)
                        .accessibilityIdentifier(FeedSourceListAccessibilityIdentifiers.renameSave(feedSource.id))
                        .padding(.top, Spacing.regular)
                    }
                }

                Text(feedSource.url)
                    .font(.system(size: 12))
                    .padding(.top, 0)
                    .padding(.bottom, Spacing.regular)
            }
            .padding(.leading, Spacing.small)
        }
        .padding(.trailing, Spacing.small)
    }

    var body: some View {
        Group {
            if isRenameEnabled {
                rowContent
                    .accessibilityElement(children: .contain)
            } else {
                NavigationLink {
                    feedSettings
                } label: {
                    rowContent
                }
                .navigationLinkIndicatorVisibility(.hidden)
            }
        }
        .accessibilityIdentifier(FeedSourceListAccessibilityIdentifiers.row(feedSource.id))
        .websiteVerificationExplanation(
            url: verificationExplanationUrl,
            onCancel: { verificationExplanationUrl = nil },
            onConfirm: {
                verificationExplanationUrl = nil
                verifyWebsite(feedSource)
            }
        )
        .contentShape(Rectangle())
        .hoverEffect()
        .listRowInsets(EdgeInsets())
        .contextMenu {
            if !isRenameEnabled {
                if feedSource.fetchFailed {
                    Label(
                        feedFlowStrings.feedFetchFailedTooltipShort,
                        systemImage: "exclamationmark.triangle.fill"
                    )
                }

                if let recoveryState, recoveryState.verificationRequired {
                    Button {
                        verificationExplanationUrl = feedSource.url
                    } label: {
                        Label(
                            verificationAvailable
                                ? feedFlowStrings.feedVerifyWebsite
                                : feedFlowStrings.feedVerificationUnsupported,
                            systemImage: "checkmark.shield"
                        )
                    }
                    .disabled(!verificationAvailable)
                }

                if recoveryState?.profileId != nil {
                    Button {
                        clearVerification(feedSource)
                    } label: {
                        Label(feedFlowStrings.feedClearVerification, systemImage: "xmark.shield")
                    }
                }

                if let websiteUrl = feedSource.websiteUrlFallback() {
                    Button {
                        openWebsite(websiteUrl)
                    } label: {
                        Label(feedFlowStrings.openWebsiteButton, systemImage: "globe")
                    }
                }

                NavigationLink {
                    feedSettings
                } label: {
                    Label(feedFlowStrings.openFeedSettings, systemImage: "gearshape")
                }

                Button {
                    isRenameEnabled = true
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.3) {
                        isTextFieldFocused = true
                    }
                } label: {
                    Label(
                        feedFlowStrings.renameFeedSourceNameButton,
                        systemImage: "rectangle.and.pencil.and.ellipsis"
                    )
                }

                Button {
                    changeFeedCategory(feedSource)
                } label: {
                    Label(feedFlowStrings.changeCategory, systemImage: "folder")
                }

                Button {
                    pinFeedSource(feedSource)
                } label: {
                    Label(
                        feedSource.isPinned ? feedFlowStrings.menuRemoveFromPinned : feedFlowStrings.menuAddToPinned,
                        systemImage: feedSource.isPinned ? "pin.slash" : "pin"
                    )
                }

                Divider()

                Button(role: .destructive) {
                    deleteFeedSource(feedSource)
                } label: {
                    Label(feedFlowStrings.deleteFeed, systemImage: "trash")
                }
            }
        }
        .onChange(of: feedSource.title) { _, newTitle in
            if !isRenameEnabled {
                feedSourceTitle = newTitle
            }
        }
    }

    private func openWebsite(_ url: String) {
        if browserSelector.openInAppBrowser() {
            guard let url = URL(string: url) else { return }
            appState.openInAppBrowser(url: url)
        } else {
            openURL(browserSelector.getUrlForDefaultBrowser(stringUrl: url))
        }
    }

    private var feedSettings: some View {
        EditFeedScreen(feedSource: feedSource)
            .environment(appState)
            .environment(browserSelector)
    }

    @ViewBuilder
    private func makeFeedFailureIcon() -> some View {
        Image(systemName: "exclamationmark.triangle.fill")
            .foregroundColor(Color(red: 1.0, green: 0.56, blue: 0.0)) // #FF8F00
            .font(.system(size: 16))
            .padding(.leading, Spacing.regular)
            .padding(.trailing, Spacing.small)
    }
}

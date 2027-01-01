//
//  AddFeedScreenContent.swift
//  FeedFlow
//
//  Created by Marco Gomiero on 16/01/24.
//  Copyright © 2024. All rights reserved.
//

import FeedFlowKit
import SwiftUI

struct AddFeedScreenContent: View {
    @Environment(AppState.self)
    private var appState
    @Environment(\.dismiss)
    private var dismiss

    @State private var showCategorySheet = false
    @FocusState private var isTextFieldFocused: Bool

    @Binding var feedURL: String
    let showError: Bool
    let errorMessage: String
    @Binding var isAddingFeed: Bool
    let notificationPermissionDenied: Bool
    var youTubeOptionsState: YouTubeOptionsState?
    @Binding var isNotificationEnabled: Bool
    let canForceAdd: Bool
    @State private var acknowledged: Bool = false

    var categorySelectorObserver: CategorySelectorObserver
    let viewModel: AddFeedViewModel

    let showCloseButton: Bool
    let updateFeedUrlTextFieldValue: (String) -> Void
    let onNotificationToggled: (Bool) -> Void
    let onOpenSettings: () -> Void
    let onHideShortsToggled: (Bool) -> Void
    let addFeed: () -> Void
    let forceAddFeed: () -> Void

    var body: some View {
        Form {
            Section(
                content: {
                    TextField(feedFlowStrings.feedUrl, text: $feedURL)
                        .keyboardType(.URL)
                        .textContentType(.URL)
                        .autocorrectionDisabled()
                        .hoverEffect()
                        .focused($isTextFieldFocused)
                        .submitLabel(.done)
                        .onSubmit {
                            if canAddFeed, !showForceAdd {
                                submit()
                            }
                        }
                        .accessibilityIdentifier(AddFeedAccessibilityIdentifiers.urlInput)
                },
                header: {
                    Text(feedFlowStrings.feedUrl)
                },
                footer: {
                    VStack(alignment: .leading, spacing: 8) {
                        Text(feedFlowStrings.feedUrlHelpText)
                            .font(.caption)
                            .foregroundColor(.secondary)

                        if showError {
                            Text(errorMessage)
                                .font(.caption)
                                .foregroundColor(.red)
                        }
                    }
                }
            )

            Section {
                Button(
                    action: {
                        isTextFieldFocused = false
                        showCategorySheet = true
                    },
                    label: {
                        HStack {
                            VStack(alignment: .leading, spacing: 4) {
                                Text(feedFlowStrings.addFeedCategoryTitle)
                                    .font(.subheadline)
                                    .foregroundColor(.secondary)

                                Text(
                                    categorySelectorObserver.selectedCategory?.name ??
                                        feedFlowStrings.noCategorySelectedHeader
                                )
                                .font(.body)
                                .foregroundColor(.primary)
                            }

                            Spacer()

                            Image(systemName: "chevron.right")
                                .font(.caption)
                                .foregroundColor(.secondary)
                        }
                        .contentShape(Rectangle())
                    }
                )
                .buttonStyle(.plain)
                .accessibilityIdentifier(AddFeedAccessibilityIdentifiers.categorySelector)
            }

            Section {
                Toggle(isOn: Binding(
                    get: { isNotificationEnabled },
                    set: {
                        isNotificationEnabled = $0
                        onNotificationToggled($0)
                    }
                )) {
                    Text(feedFlowStrings.enableNotificationsForFeed)
                }

                if isNotificationEnabled && notificationPermissionDenied {
                    Text(feedFlowStrings.feedNotificationsPermissionNeeded)
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                    Button(feedFlowStrings.settingsNotificationsOpenSettingsButton, action: onOpenSettings)
                }
            }

            if let options = youTubeOptionsState, options.showHideShortsToggle {
                Section {
                    Toggle(
                        feedFlowStrings.hideYoutubeShorts,
                        isOn: Binding(
                            get: { options.hideShorts },
                            set: { onHideShortsToggled($0) }
                        )
                    )
                    .disabled(isAddingFeed)
                    .accessibilityIdentifier(AddFeedAccessibilityIdentifiers.hideYoutubeShorts)
                } footer: {
                    Text(feedFlowStrings.hideYoutubeShortsDescription)
                }
            }

            if showForceAdd {
                Section {
                    VStack(alignment: .leading, spacing: 20) {
                        Toggle(isOn: $acknowledged) {
                            Text(feedFlowStrings.addFeedAnywayAcknowledgement)
                                .font(.subheadline)
                        }

                        Button(
                            action: {
                                isAddingFeed = true
                                forceAddFeed()
                            },
                            label: {
                                if isAddingFeed {
                                    ProgressView()
                                        .frame(maxWidth: .infinity)
                                } else {
                                    Text(feedFlowStrings.addFeedAnywayButton)
                                        .frame(maxWidth: .infinity)
                                }
                            }
                        )
                        .buttonStyle(.bordered)
                        .disabled(!acknowledged || isAddingFeed)
                    }
                    .padding(.vertical, 4)
                }
            }
        }
        .onChange(of: showError) { _, newValue in
            if !newValue {
                acknowledged = false
            }
        }
        .scrollContentBackground(.hidden)
        .scrollDismissesKeyboard(.interactively)
        .background(Color.secondaryBackgroundColor)
        .navigationTitle(feedFlowStrings.addFeed)
        .navigationBarTitleDisplayMode(.inline)
        .onChange(of: feedURL) {
            updateFeedUrlTextFieldValue(feedURL)
        }
        .sheet(isPresented: $showCategorySheet) {
            EditCategorySheetContainer(
                viewModel: viewModel,
                categorySelectorObserver: categorySelectorObserver,
                onSave: {}
            )
            .snackbarPresentationSurface(in: appState)
        }
        .toolbar {
            ToolbarItemGroup(placement: .navigationBarLeading) {
                if showCloseButton {
                    Button(action: {
                        dismiss()
                    }, label: {
                        if isiOS26OrLater() {
                            Image(systemName: "xmark")
                                .scaleEffect(0.8)
                        } else {
                            Image(systemName: "xmark.circle")
                        }
                    })
                    .accessibilityLabel(feedFlowStrings.closeButtonContentDescription)
                }
            }

            ToolbarItemGroup(placement: .navigationBarTrailing) {
                if !showForceAdd {
                    saveButton
                }
            }
        }
    }

    private var showForceAdd: Bool {
        showError && canForceAdd
    }

    private var canAddFeed: Bool {
        !feedURL.isEmpty && !isAddingFeed
    }

    private func submit() {
        isTextFieldFocused = false
        isAddingFeed = true
        addFeed()
    }

    private var saveButton: some View {
        Button {
            submit()
        } label: {
            if isAddingFeed {
                ProgressView()
            } else {
                Text(feedFlowStrings.feedSuggestionAdd).bold()
            }
        }
        .disabled(!canAddFeed)
        .accessibilityIdentifier(AddFeedAccessibilityIdentifiers.saveButton)
    }
}

// Previews disabled - require AddFeedViewModel instance

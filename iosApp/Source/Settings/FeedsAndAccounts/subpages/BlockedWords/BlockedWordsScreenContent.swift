//
//  BlockedWordsScreenContent.swift
//  FeedFlow
//
//  Created by Marco Gomiero on 21/09/25.
//  Copyright © 2025 FeedFlow. All rights reserved.
//

import FeedFlowKit
import SwiftUI

struct BlockedWordsScreenContent: View {
    @State private var newWord: String = ""
    @State private var loadingPhase: DelayedLoadingPhase = .pending
    @State private var wordToRemove: String?

    let words: [String]
    let isLoading: Bool
    let onAddWord: (String) -> Void
    let onRemoveWord: (String) -> Void

    var body: some View {
        Form {
            Section {
                HStack {
                    TextField(feedFlowStrings.addWordPlaceholder, text: $newWord)
                        .autocorrectionDisabled()
                        .textInputAutocapitalization(.never)
                        .accessibilityIdentifier(BlockedWordsAccessibilityIdentifiers.input)
                        .onSubmit {
                            addWord()
                        }
                        .hoverEffect()

                    if !newWord.isEmpty {
                        Button {
                            addWord()
                        } label: {
                            Image(systemName: "checkmark.circle.fill")
                                .tint(.green)
                                // Grows the hit area to 44 pt without moving the icon or making the row taller
                                .padding(Spacing.small + Spacing.xsmall)
                                .contentShape(Rectangle())
                                .padding(-(Spacing.small + Spacing.xsmall))
                        }
                        // Borderless keeps the Form row from firing this button on any tap in the row
                        .buttonStyle(.borderless)
                        .accessibilityLabel(feedFlowStrings.addWordPlaceholder)
                        .accessibilityIdentifier(BlockedWordsAccessibilityIdentifiers.addButton)
                        .hoverEffect()
                    }
                }
            } header: {
                Text(feedFlowStrings.addWordPlaceholder)
            } footer: {
                Text(feedFlowStrings.blockedWordsDescription)
            }

            switch loadingPhase {
            case .pending:
                EmptyView()
            case .spinner:
                Section {
                    ProgressView()
                        .frame(maxWidth: .infinity, alignment: .center)
                }
            case .ready:
                wordsSection
            }
        }
        .alert(
            feedFlowStrings.removeBlockedWordConfirmationTitle,
            isPresented: Binding(
                get: { wordToRemove != nil },
                set: {
                    if !$0 {
                        wordToRemove = nil
                    }
                }
            ),
            presenting: wordToRemove
        ) { word in
            Button(feedFlowStrings.cancelButton, role: .cancel) {}
            Button(feedFlowStrings.removeBlockedWordButton, role: .destructive) {
                onRemoveWord(word)
            }
        } message: { word in
            Text(feedFlowStrings.removeBlockedWordConfirmationMessage(word))
        }
        .scrollContentBackground(.hidden)
        .scrollDismissesKeyboard(.interactively)
        .background(Color.secondaryBackgroundColor)
        .delayedLoadingPhase(isLoading: isLoading, phase: $loadingPhase)
    }

    @ViewBuilder private var wordsSection: some View {
        if words.isEmpty {
            Section {
                Text(feedFlowStrings.blockedWordsEmptyState)
                    .foregroundColor(.secondary)
                    .frame(maxWidth: .infinity, alignment: .center)
            }
        } else {
            Section(feedFlowStrings.settingsBlockedWords) {
                ForEach(words, id: \.self) { word in
                    HStack {
                        Text(word)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .accessibilityIdentifier(BlockedWordsAccessibilityIdentifiers.row(word))

                        Button {
                            wordToRemove = word
                        } label: {
                            Image(systemName: "trash")
                                .foregroundColor(.red)
                        }
                        .buttonStyle(.borderless)
                        .accessibilityLabel(feedFlowStrings.removeBlockedWord(word))
                        .accessibilityIdentifier(BlockedWordsAccessibilityIdentifiers.deleteButton(word))
                    }
                }
            }
        }
    }

    private func addWord() {
        let trimmedWord = newWord.trimmingCharacters(in: .whitespacesAndNewlines)
        if !trimmedWord.isEmpty {
            onAddWord(trimmedWord)
            newWord = ""
        }
    }
}

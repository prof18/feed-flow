//
//  NoFeedsBottomSheet.swift
//  FeedFlow
//
//  Created by Marco Gomiero on 07/01/24.
//  Copyright © 2024. All rights reserved.
//

import FeedFlowKit
import SwiftUI

struct NoFeedsBottomSheet: View {
    @Environment(\.dismiss)
    private var dismiss
    @Environment(AppState.self)
    private var appState

    /// Just tall enough for the three rows; scales with the text size so larger text still fits.
    @ScaledMetric
    private var sheetHeight: CGFloat = 300

    let onFeedSuggestionsClick: () -> Void
    let onImportExportClick: () -> Void

    var body: some View {
        NavigationStack {
            List {
                Button {
                    onFeedSuggestionsClick()
                } label: {
                    optionLabel(feedFlowStrings.feedSuggestionsLink, systemImage: "lightbulb")
                }

                Button {
                    onImportExportClick()
                } label: {
                    optionLabel(feedFlowStrings.importFromOpmlButton, systemImage: "square.and.arrow.down")
                }

                Button {
                    dismiss()
                    appState.navigate(route: CommonViewRoute.accounts)
                } label: {
                    optionLabel(feedFlowStrings.syncWithAccountButton, systemImage: "arrow.triangle.2.circlepath")
                }
            }
            .listStyle(.insetGrouped)
            .scrollContentBackground(.hidden)
            .background(Color.secondaryBackgroundColor)
            .navigationTitle(feedFlowStrings.otherWaysToStartButton)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button {
                        dismiss()
                    } label: {
                        Text(feedFlowStrings.actionDone).bold()
                    }
                }
            }
        }
        .presentationDetents([.height(sheetHeight)])
        .presentationBackground(Color.secondaryBackgroundColor)
    }

    private func optionLabel(_ title: String, systemImage: String) -> some View {
        Label {
            Text(title)
                .foregroundStyle(Color.primary)
        } icon: {
            Image(systemName: systemImage)
        }
    }
}

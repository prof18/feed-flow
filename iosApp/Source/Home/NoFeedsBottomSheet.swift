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

    let onFeedSuggestionsClick: () -> Void
    let onImportExportClick: () -> Void

    var body: some View {
        NavigationStack {
            List {
                Button {
                    onFeedSuggestionsClick()
                } label: {
                    Label(feedFlowStrings.feedSuggestionsLink, systemImage: "lightbulb")
                }

                Button {
                    onImportExportClick()
                } label: {
                    Label(feedFlowStrings.importFromOpmlButton, systemImage: "square.and.arrow.down")
                }

                Button {
                    dismiss()
                    appState.navigate(route: CommonViewRoute.accounts)
                } label: {
                    Label(feedFlowStrings.syncWithAccountButton, systemImage: "arrow.triangle.2.circlepath")
                }
            }
            .listStyle(.insetGrouped)
            .scrollContentBackground(.hidden)
            .background(isiOS26OrLater() ? Color.clear : Color.secondaryBackgroundColor)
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
        .background(Color.secondaryBackgroundColor)
        .presentationDetents([.medium, .large])
    }
}

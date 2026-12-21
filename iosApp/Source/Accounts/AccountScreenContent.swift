//
//  AccountScreenContent.swift
//  FeedFlow
//
//  Created by Marco Gomiero on 28/06/24.
//  Copyright © 2024 FeedFlow. All rights reserved.
//

import FeedFlowKit
import SwiftUI

struct AccountsScreenContent: View {
    let syncAccount: SyncAccounts
    let supportedAccounts: [SyncAccounts]

    var body: some View {
        Form {
            Section {
                VStack(alignment: .leading, spacing: Spacing.small) {
                    Text(feedFlowStrings.accountsDescription)
                    if syncAccount != .local {
                        Text(feedFlowStrings.accountsSingleProviderExplanation)
                    }
                }
                .font(.subheadline)
                .foregroundStyle(.secondary)
                .listRowBackground(Color.clear)
                .listRowInsets(EdgeInsets(top: 0, leading: 16, bottom: 0, trailing: 16))
            }

            accountsSection(
                title: feedFlowStrings.accountsBackupServicesTitle,
                description: feedFlowStrings.accountsBackupDescription,
                accounts: supportedAccounts.filter { $0 != .local && $0.isBackupProvider() }
            )
            accountsSection(
                title: feedFlowStrings.accountsReaderServicesTitle,
                description: feedFlowStrings.accountsReaderDescription,
                accounts: supportedAccounts.filter { $0 != .local && !$0.isBackupProvider() }
            )
        }
        .navigationBarTitleDisplayMode(.inline)
        .navigationTitle(feedFlowStrings.settingsAccounts)
    }

    @ViewBuilder
    private func accountsSection(title: String, description: String, accounts: [SyncAccounts]) -> some View {
        if !accounts.isEmpty {
            Section {
                ForEach(accounts, id: \.self) { account in
                    AccountRow(account: account, connectedAccount: syncAccount)
                }
            } header: {
                Text(title)
            } footer: {
                Text(description)
            }
        }
    }
}

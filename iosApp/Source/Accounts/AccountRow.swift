//
//  AccountRow.swift
//  FeedFlow
//

import FeedFlowKit
import SwiftUI

struct AccountRow: View {
    @Environment(AppState.self)
    private var appState

    let account: SyncAccounts
    let connectedAccount: SyncAccounts

    var body: some View {
        switch account {
        case .dropbox:
            row("Dropbox", id: "dropbox", destination: DropboxSyncScreen()) { providerIcon("dropbox", size: 32) }

        case .googleDrive:
            row("Google Drive", id: "google_drive", destination: GoogleDriveSyncScreen()) {
                providerIcon("googledrive")
            }

        case .icloud:
            row("iCloud", id: "icloud", destination: ICloudSyncScreen()) {
                Image(systemName: "icloud")
                    .fontWeight(.bold)
                    .foregroundStyle(.blue)
            }

        case .freshRss:
            row("FreshRSS", id: "fresh_rss", destination: FreshRssSyncScreen()) { providerIcon("freshrss") }

        case .miniflux:
            row("Miniflux", id: "miniflux", destination: MinifluxSyncScreen()) { providerIcon("miniflux") }

        case .bazqux:
            row("BazQux", id: "bazqux", destination: BazquxSyncScreen()) { providerIcon("bazqux") }

        case .feedbin:
            row("Feedbin", id: "feedbin", destination: FeedbinSyncScreen()) { providerIcon("feedbin") }

        case .local:
            EmptyView()
        }
    }

    private var isConnected: Bool {
        account == connectedAccount
    }

    private var isAvailable: Bool {
        isConnected || connectedAccount == .local
    }

    private func row(
        _ name: String,
        id: String,
        destination: some View,
        @ViewBuilder icon: () -> some View
    ) -> some View {
        NavigationLink(destination: destination.environment(appState)) {
            HStack {
                Label {
                    Text(name)
                } icon: {
                    icon()
                }
                if isConnected {
                    Spacer()
                    Image(systemName: "checkmark")
                        .accessibilityLabel(feedFlowStrings.accountsConnectedStatus)
                }
            }
            .opacity(isAvailable ? 1 : 0.4)
        }
        .disabled(!isAvailable)
        .accessibilityIdentifier(AccountAccessibilityIdentifiers.provider(id))
    }

    private func providerIcon(_ name: String, size: CGFloat = 22) -> some View {
        Image(name)
            .renderingMode(.template)
            .resizable()
            .scaledToFit()
            .frame(width: size, height: size)
            .foregroundStyle(.blue)
    }
}

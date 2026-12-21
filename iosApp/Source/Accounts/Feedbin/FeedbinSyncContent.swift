//
//  FeedbinSyncContent.swift
//  FeedFlow
//
//  Created by Marco Gomiero.
//  Copyright © 2025 FeedFlow. All rights reserved.
//

import FeedFlowKit
import SwiftUI

struct FeedbinSyncContent: View {
    let uiState: AccountConnectionUiState
    let isLoginLoading: Bool
    let hasLocalSubscriptions: Bool
    let loginError: ServerAccountError.Login?
    let onLoginErrorEdited: () -> Void
    let onDisconnectClick: () -> Void
    let onLoginClick: (String, String) -> Void

    var body: some View {
        content
            .navigationTitle("Feedbin")
    }

    @ViewBuilder private var content: some View {
        switch uiState {
        case is AccountConnectionUiState.Loading:
            loadingView()
        case is AccountConnectionUiState.Unlinked:
            disconnectedView()
        case let linked as AccountConnectionUiState.Linked:
            makeLinkedScreen(state: linked)
        default:
            EmptyView()
        }
    }

    private func loadingView() -> some View {
        VStack {
            Spacer()
            DelayedProgressView()
            Spacer()
        }
    }

    private func disconnectedView() -> some View {
        ServerLoginForm(
            usernameHint: feedFlowStrings.feedbinUsernameHint,
            isUsernameEmail: true,
            passwordHint: feedFlowStrings.feedbinPasswordHint,
            isLoginLoading: isLoginLoading,
            hasLocalSubscriptions: hasLocalSubscriptions,
            errorMessage: loginError.map {
                feedFlowStrings.serverAccountErrorMessage(error: $0, account: .feedbin)
            },
            errorField: loginError?.field,
            onErrorEdited: onLoginErrorEdited,
            onLoginClick: { _, username, password in onLoginClick(username, password) }
        )
    }

    @ViewBuilder
    private func makeLinkedScreen(state: AccountConnectionUiState.Linked) -> some View {
        VStack {
            Form {
                makeSyncInfoView(state: state)

                Section {
                    switch onEnum(of: state.syncState) {
                    case .loading:
                        HStack {
                            ProgressView()
                                .padding(.leading, 0)

                            Text(feedFlowStrings.accountRefreshProgress)
                                .font(.body)
                                .padding(.horizontal, Spacing.regular)
                        }

                    case .none:
                        Text(feedFlowStrings.noFeedbinSyncYet)
                            .font(.body)

                    case .synced:
                        EmptyView()
                    }
                }

                DisconnectAccountButton(
                    kind: .readerService,
                    isDisabled: state.syncState is AccountSyncUIState.Loading,
                    onConfirm: onDisconnectClick
                )
            }
        }
    }

    @ViewBuilder
    private func makeSyncInfoView(state: AccountConnectionUiState.Linked) -> some View {
        Section {
            VStack(alignment: .leading) {
                Text(feedFlowStrings.feedbinAccountConnected)
                    .font(.body)
                    .multilineTextAlignment(.leading)

                if let account = state.signedInAccount {
                    SignedInAccountView(account: account)
                }

                if let syncedState = state.syncState as? AccountSyncUIState.Synced {
                    VStack(alignment: .leading) {
                        if let lastDownloadDate = syncedState.lastDownloadDate {
                            Text(feedFlowStrings.feedbinLastSync(lastDownloadDate))
                                .font(.footnote)
                        }
                    }
                    .padding(.top, Spacing.regular)
                }
            }
        }
    }
}

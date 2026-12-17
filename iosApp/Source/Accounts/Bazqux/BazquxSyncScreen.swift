//
//  BazquxSyncScreen.swift
//  FeedFlow
//
//  Created by Marco Gomiero.
//  Copyright © 2025 FeedFlow. All rights reserved.
//

import FeedFlowKit
import SwiftUI

struct BazquxSyncScreen: View {
    @Environment(AppState.self)
    private var appState
    @StateObject private var vmStoreOwner = VMStoreOwner<BazquxSyncViewModel>(
        Deps.shared.getBazquxSyncViewModel()
    )

    @State private var uiState: AccountConnectionUiState = .Loading()
    @State private var isLoginLoading = false
    @State private var hasLocalSubscriptions = false
    @State private var didHandleLinkedAccount = false
    @State private var loginError: ServerAccountError.Login?

    let onAccountLinked: (() -> Void)?

    var body: some View {
        BazquxSyncContent(
            uiState: uiState,
            isLoginLoading: isLoginLoading,
            hasLocalSubscriptions: hasLocalSubscriptions,
            loginError: loginError,
            onLoginErrorEdited: { loginError = nil },
            onDisconnectClick: {
                vmStoreOwner.instance.disconnect()
            },
            onLoginClick: { username, password in
                loginError = nil
                vmStoreOwner.instance.login(
                    username: username,
                    password: password
                )
            }
        )
        .loadingDialog(isLoading: isLoginLoading)
        .task {
            for await state in vmStoreOwner.instance.uiState {
                self.uiState = state
                if uiState is AccountConnectionUiState.Linked,
                   !didHandleLinkedAccount,
                   let onAccountLinked {
                    didHandleLinkedAccount = true
                    do {
                        try await Task.sleep(for: .seconds(1))
                    } catch {
                        return
                    }
                    onAccountLinked()
                }
            }
        }
        .task {
            for await state in vmStoreOwner.instance.loginLoading {
                self.isLoginLoading = state as? Bool ?? false
            }
        }
        .task {
            for await state in vmStoreOwner.instance.hasLocalSubscriptions {
                self.hasLocalSubscriptions = state as? Bool ?? false
            }
        }
        .task {
            for await error in vmStoreOwner.instance.errorState {
                switch onEnum(of: error) {
                case let .login(error):
                    loginError = error
                case let .sync(error):
                    appState.snackbarQueue.append(
                        SnackbarData(
                            title: feedFlowStrings.serverAccountErrorMessage(error: error, account: .bazqux),
                            subtitle: nil,
                            showBanner: true
                        )
                    )
                }
            }
        }
    }
}

import SwiftUI

struct ServerAccountConnectSection: View {
    @Binding var showConfirmation: Bool

    let isLoginLoading: Bool
    let hasLocalSubscriptions: Bool
    let onConnectClick: () -> Void
    let onConfirm: () -> Void

    var body: some View {
        Section {
            if hasLocalSubscriptions {
                Text(feedFlowStrings.serverAccountSubscriptionsWarning)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }

            Button(
                action: onConnectClick,
                label: {
                    HStack {
                        Spacer()
                        Text(feedFlowStrings.accountConnectButton)
                        Spacer()
                    }
                }
            )
            .disabled(isLoginLoading)
            .accessibilityIdentifier(AccountAccessibilityIdentifiers.connectButton)
        }
        .alert(feedFlowStrings.serverAccountReplaceLocalTitle, isPresented: $showConfirmation) {
            Button(feedFlowStrings.cancelButton, role: .cancel) {}
            Button(feedFlowStrings.serverAccountReplaceAndConnectButton, role: .destructive) {
                onConfirm()
            }
        } message: {
            Text(feedFlowStrings.serverAccountReplaceLocalMessage)
        }
    }
}

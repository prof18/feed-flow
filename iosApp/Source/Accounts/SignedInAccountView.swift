//
//  SignedInAccountView.swift
//  FeedFlow
//

import FeedFlowKit
import SwiftUI

struct SignedInAccountView: View {
    let account: SignedInAccount

    var body: some View {
        VStack(alignment: .leading) {
            Text(feedFlowStrings.accountSignedInAs(account.username))
                .accessibilityIdentifier(AccountAccessibilityIdentifiers.signedInLabel)
            if let serverHost = account.serverHost {
                Text(feedFlowStrings.accountServerHost(serverHost))
            }
        }
        .font(.body)
        .padding(.top, Spacing.small)
    }
}

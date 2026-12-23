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
            Text(AttributedString(boldValue: account.username, in: feedFlowStrings.accountSignedInAs))
                .accessibilityIdentifier(AccountAccessibilityIdentifiers.signedInLabel)
            if let serverHost = account.serverHost {
                Text(AttributedString(boldValue: serverHost, in: feedFlowStrings.accountServerHost))
            }
        }
        .font(.body)
        .padding(.top, Spacing.small)
    }
}

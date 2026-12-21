//
//  NoFeedsSourceView.swift
//  FeedFlow
//
//  Created by Marco Gomiero on 30/03/23.
//  Copyright © 2023 FeedFlow. All rights reserved.
//

import FeedFlowKit
import SwiftUI

struct NoFeedsSourceView: View {
    let onAddFeedClick: () -> Void
    let onOtherWaysToStartClick: () -> Void

    var body: some View {
        VStack {
            Text(feedFlowStrings.noFeedsYetTitle)
                .font(.headline)

            Button(
                action: {
                    onAddFeedClick()
                },
                label: {
                    Text(feedFlowStrings.addFeed)
                        .frame(maxWidth: .infinity)
                }
            )
            .buttonStyle(.borderedProminent)
            .padding(.top, Spacing.regular)
            .padding(.horizontal, Spacing.medium)

            Button(feedFlowStrings.otherWaysToStartButton, action: onOtherWaysToStartClick)
                .padding(.top, Spacing.regular)
        }
        .frame(maxWidth: Spacing.emptyStateMaxWidth)
    }
}

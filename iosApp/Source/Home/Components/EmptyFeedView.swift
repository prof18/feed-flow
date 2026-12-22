//
//  EmptyFeedView.swift
//  FeedFlow
//
//  Created by Marco Gomiero on 30/03/23.
//  Copyright © 2023 FeedFlow. All rights reserved.
//

import FeedFlowKit
import SwiftUI

struct EmptyFeedView: View {
    @Environment(\.horizontalSizeClass)
    private var horizontalSizeClass

    let currentFeedFilter: FeedFilter
    let nextFeedPreviewState: NextFeedPreviewState
    let onReloadClick: () -> Void
    let onBackToTimelineClick: () -> Void
    let openDrawer: () -> Void
    let onNavigateToNextFeed: () -> Void
    let columnVisibility: NavigationSplitViewVisibility

    var body: some View {
        VStack {
            if currentFeedFilter is FeedFilter.Read {}

            Text(currentFeedFilter.getEmptyMessage())
                .font(.body)
                .multilineTextAlignment(.center)

            Button(
                action: {
                    if currentFeedFilter is FeedFilter.Bookmarks || currentFeedFilter is FeedFilter.Read {
                        onBackToTimelineClick()
                    } else {
                        onReloadClick()
                    }
                },
                label: {
                    Text(currentFeedFilter.getButtonText())
                        .frame(maxWidth: .infinity)
                }
            )
            .buttonStyle(.bordered)
            .padding(.top, Spacing.regular)
            .padding(.horizontal, Spacing.medium)

            // A collapsed split view reports `.all` even though only the timeline column is on screen.
            if horizontalSizeClass == .compact || columnVisibility != .all {
                Button(
                    action: openDrawer,
                    label: {
                        Text(feedFlowStrings.openAnotherFeed)
                            .frame(maxWidth: .infinity)
                    }
                )
                .buttonStyle(.bordered)
                .padding(.top, Spacing.regular)
                .padding(.horizontal, Spacing.medium)
            }

            if let enabledState = nextFeedPreviewState
                as? NextFeedPreviewState.NextFeedPreviewEnabledState {
                NextFeedButton(
                    title: enabledState.title ?? feedFlowStrings.noCategory,
                    onNavigateNext: onNavigateToNextFeed
                )
                .padding(.top, Spacing.regular)
                .padding(.horizontal, Spacing.medium)
            }
        }
        .frame(maxWidth: Spacing.emptyStateMaxWidth)
    }
}

private extension FeedFilter {
    func getEmptyMessage() -> String {
        switch self {
        case is FeedFilter.Read:
            return feedFlowStrings.readArticlesEmptyScreenMessage

        case is FeedFilter.Bookmarks:
            return feedFlowStrings.bookmarkedArticlesEmptyScreenMessage

        default:
            return feedFlowStrings.emptyFeedMessage
        }
    }

    func getButtonText() -> String {
        switch self {
        case is FeedFilter.Read, is FeedFilter.Bookmarks:
            return feedFlowStrings.emptyScreenBackToTimeline

        default:
            return feedFlowStrings.refreshFeeds
        }
    }
}

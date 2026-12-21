import FeedFlowKit
import SwiftUI

/// The confirmations of the actions that change many articles at once, titled with the feed or filter they act on.
struct BulkActionDialogs: ViewModifier {
    let feedFilter: FeedFilter
    @Binding var showMarkAllRead: Bool
    @Binding var showDeleteOldArticles: Bool
    let onMarkAllRead: (FeedFilter) -> Void
    let onDeleteOldArticles: (FeedFilter) -> Void

    func body(content: Content) -> some View {
        content
            .alert(
                BulkActionConfirmationsKt.markAllReadConfirmationTitle(feedFlowStrings, feedFilter: feedFilter),
                isPresented: $showMarkAllRead
            ) {
                Button(feedFlowStrings.cancelButton, role: .cancel) {}
                Button(feedFlowStrings.menuMarkAsRead) {
                    onMarkAllRead(feedFilter)
                }
                .accessibilityIdentifier(HomeAlertAccessibilityIdentifiers.markAllReadConfirmButton)
            } message: {
                Text(feedFlowStrings.markAllReadConfirmationMessage)
            }
            .alert(
                BulkActionConfirmationsKt.clearOldArticlesConfirmationTitle(feedFlowStrings, feedFilter: feedFilter),
                isPresented: $showDeleteOldArticles
            ) {
                Button(feedFlowStrings.cancelButton, role: .cancel) {}
                Button(feedFlowStrings.deleteFeed, role: .destructive) {
                    onDeleteOldArticles(feedFilter)
                }
            } message: {
                Text(feedFlowStrings.clearOldArticlesConfirmationMessage)
            }
            // The title would no longer name what the action applies to.
            .onChange(of: feedFilter) {
                showMarkAllRead = false
                showDeleteOldArticles = false
            }
    }
}

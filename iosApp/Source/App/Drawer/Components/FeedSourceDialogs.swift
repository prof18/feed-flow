import FeedFlowKit
import SwiftUI

struct DeleteFeedSourceDialog: View {
    @Binding var isPresented: Bool
    @Binding var feedToDelete: FeedSource?
    let onDelete: (FeedSource) -> Void

    var body: some View {
        EmptyView()
            .alert(feedFlowStrings.deleteNamedTitle(feedToDelete?.title ?? ""), isPresented: $isPresented) {
                Button(feedFlowStrings.cancelButton, role: .cancel) {
                    feedToDelete = nil
                }
                Button(feedFlowStrings.deleteFeed, role: .destructive) {
                    if let feed = feedToDelete {
                        onDelete(feed)
                    }
                    feedToDelete = nil
                }
            } message: {
                Text(feedFlowStrings.deleteFeedConfirmationMessage)
            }
    }
}

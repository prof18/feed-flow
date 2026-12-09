import FeedFlowKit
import SwiftUI

struct DeleteAllFeedsInCategoryDialog: View {
    @Binding var isPresented: Bool
    @Binding var categoryToDeleteAllFeeds: FeedSourceCategory?
    let onDeleteAllFeeds: (String) -> Void

    var body: some View {
        EmptyView()
            .alert(
                feedFlowStrings.deleteAllFeedsInNamedCategoryTitle(categoryToDeleteAllFeeds?.title ?? ""),
                isPresented: $isPresented
            ) {
                Button(feedFlowStrings.cancelButton, role: .cancel) {
                    categoryToDeleteAllFeeds = nil
                }
                Button(feedFlowStrings.deleteFeed, role: .destructive) {
                    if let category = categoryToDeleteAllFeeds {
                        onDeleteAllFeeds(category.id)
                    }
                    categoryToDeleteAllFeeds = nil
                }
            } message: {
                Text(feedFlowStrings.deleteAllFeedsConfirmationMessage)
            }
    }
}

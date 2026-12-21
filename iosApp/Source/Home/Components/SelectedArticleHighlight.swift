import FeedFlowKit
import SwiftUI

/// Marks the article chosen with the arrow keys: a card gets an outline of its own shape, a list row a tint.
struct SelectedArticleHighlight: View {
    let feedLayout: FeedLayout

    var body: some View {
        switch feedLayout {
        case .card:
            outline.padding(Spacing.small)
        case .bigImage, .grid:
            outline
                .padding(.horizontal, Spacing.regular)
                .padding(.vertical, Spacing.small)
        default:
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .fill(Color.accentColor.opacity(0.15))
                .padding(.horizontal, Spacing.xsmall)
                .padding(.vertical, Spacing.xxsmall)
        }
    }

    private var outline: some View {
        RoundedRectangle(cornerRadius: 16, style: .continuous)
            .strokeBorder(Color.accentColor, lineWidth: 3)
    }
}

extension View {
    func selectedArticleHighlight(_ isSelected: Bool, feedLayout: FeedLayout) -> some View {
        overlay {
            if isSelected {
                SelectedArticleHighlight(feedLayout: feedLayout)
                    .allowsHitTesting(false)
            }
        }
    }
}

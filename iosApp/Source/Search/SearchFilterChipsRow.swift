import FeedFlowKit
import SwiftUI

struct SearchFilterChipsRow: View {
    let filters: [SearchFilter]
    let selectedFilter: SearchFilter
    let label: (SearchFilter) -> String
    let onFilterSelected: (SearchFilter) -> Void

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(filters, id: \.self) { filter in
                    SearchFilterChip(
                        label: label(filter),
                        isSelected: filter == selectedFilter,
                        accessibilityIdentifier: SearchAccessibilityIdentifiers.filter(filter),
                        onTap: { onFilterSelected(filter) }
                    )
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 8)
        }
    }
}

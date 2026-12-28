import SwiftUI

struct ReaderFontFamilyPicker: View {
    let title: String
    let options: [ReaderFontOption]
    let selection: String
    let accessibilityIdentifier: String
    let onSelectionChange: (String) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(title)
                .font(.subheadline.weight(.medium))
                .foregroundStyle(.secondary)
                .padding(.horizontal, 4)

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 10) {
                    ForEach(options) { option in
                        fontFamilyTile(
                            option: option,
                            isSelected: option.id == selection,
                            accessibilityIdentifier: "\(accessibilityIdentifier)_\(option.id)",
                            onSelect: { onSelectionChange(option.id) }
                        )
                    }
                }
                .padding(.horizontal, 20)
            }
            .scrollClipDisabled()
            .padding(.horizontal, -20)

            if let note = options.first(where: { $0.id == selection })?.note {
                Text(note)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .padding(.horizontal, 4)
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier(accessibilityIdentifier)
    }

    private func fontFamilyTile(
        option: ReaderFontOption,
        isSelected: Bool,
        accessibilityIdentifier: String,
        onSelect: @escaping () -> Void
    ) -> some View {
        Button(action: onSelect) {
            VStack(spacing: 6) {
                Text(verbatim: "Aa")
                    .font(option.font(size: 28, weight: 400))
                    .frame(height: 36)
                Text(option.label)
                    .font(.caption2.weight(isSelected ? .semibold : .regular))
                    .multilineTextAlignment(.center)
                    .lineLimit(2, reservesSpace: true)
            }
            .foregroundStyle(isSelected ? Color.accentColor : Color.primary)
            .frame(width: 92, height: 92)
            .background(
                isSelected ? Color.accentColor.opacity(0.12) : Color(.tertiarySystemBackground),
                in: RoundedRectangle(cornerRadius: 16, style: .continuous)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .strokeBorder(isSelected ? Color.accentColor : Color.clear, lineWidth: 2)
            )
            .contentShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
        }
        .buttonStyle(.plain)
        .animation(.snappy(duration: 0.2), value: isSelected)
        .accessibilityLabel(option.label)
        .accessibilityAddTraits(isSelected ? .isSelected : [])
        .accessibilityIdentifier(accessibilityIdentifier)
    }
}

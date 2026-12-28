import SwiftUI

struct ReaderTextSettingSliderRow: View {
    let title: String
    let valueLabel: String
    let valueAccessibilityIdentifier: String
    let value: Double
    let scale: ReaderSliderScale
    let onValueChange: (Double) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                Text(title)
                    .font(.subheadline.weight(.medium))
                Spacer()
                Text(valueLabel)
                    .font(.subheadline.weight(.semibold).monospacedDigit())
                    .foregroundStyle(.secondary)
                    .contentTransition(.numericText(value: value))
                    .accessibilityIdentifier(valueAccessibilityIdentifier)
            }

            // Rounded by hand: a stepped Slider draws a tick for every value on iOS 26.
            Slider(
                value: Binding(
                    get: { value },
                    set: { newValue in
                        let rounded = newValue.rounded()
                        if rounded != value {
                            onValueChange(rounded)
                        }
                    }
                ),
                in: scale.range
            ) {
                Text(title)
            } minimumValueLabel: {
                Image(systemName: scale.minimumIcon)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            } maximumValueLabel: {
                Image(systemName: scale.maximumIcon)
                    .font(.body)
                    .foregroundStyle(.secondary)
            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 12)
    }
}

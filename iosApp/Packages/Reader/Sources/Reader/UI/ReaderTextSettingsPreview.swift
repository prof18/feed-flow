import SwiftUI

/// Fixed height, so dragging a size slider never moves the slider under the finger.
struct ReaderTextSettingsPreview: View {
    let settings: ReaderTextSettings
    let defaultTitleFontSize: Double
    let strings: ReaderViewStrings
    let fontOptions: [ReaderFontOption]

    var body: some View {
        VStack(alignment: .leading, spacing: settings.titleFontSize * 0.35) {
            Text(strings.previewTitle)
                .font(readerFont(id: settings.headlineFontId, size: settings.titleFontSize, weight: 700))
                // A larger title gets one line so the body stays visible in the fixed-height preview.
                .lineLimit(settings.titleFontSize > defaultTitleFontSize ? 1 : 2)
                .fixedSize(horizontal: false, vertical: true)
            Text(strings.previewBody)
                .font(readerFont(id: settings.bodyFontId, size: settings.fontSize, weight: 400))
                // The page uses line-height 1.5 + step / 10; lineSpacing adds to the ~1.2 natural line height.
                .lineSpacing(settings.fontSize * (0.3 + settings.lineHeight / 10))
                .fixedSize(horizontal: false, vertical: true)
        }
        .foregroundStyle(Color(ReaderTheme.foreground))
        .frame(maxWidth: .infinity, alignment: .topLeading)
        .padding(20)
        .frame(height: 230, alignment: .top)
        .clipped()
        .mask(
            LinearGradient(
                stops: [.init(color: .black, location: 0.75), .init(color: .clear, location: 1)],
                startPoint: .top,
                endPoint: .bottom
            )
        )
        .background(
            Color(ReaderTheme.background),
            in: RoundedRectangle(cornerRadius: 20, style: .continuous)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 20, style: .continuous)
                .strokeBorder(Color(.separator).opacity(0.5), lineWidth: 0.5)
        )
        .animation(.snappy(duration: 0.2), value: settings.headlineFontId)
        .animation(.snappy(duration: 0.2), value: settings.bodyFontId)
        .accessibilityHidden(true)
    }

    private func readerFont(id: String, size: Double, weight: Int) -> Font {
        fontOptions.first { $0.id == id }?.font(size: size, weight: weight) ?? .system(size: size)
    }
}

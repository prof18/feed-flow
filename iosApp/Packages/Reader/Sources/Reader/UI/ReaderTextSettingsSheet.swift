import SwiftUI

struct ReaderTextSettingsSheet: View {
    let settings: ReaderTextSettings
    let defaults: ReaderTextSettings
    let actions: ReaderViewActions
    let lineHeightLabel: (Int) -> String
    let pageUpdates: ReaderPageTextUpdates
    @Binding var isPresented: Bool

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 24) {
                    ReaderTextSettingsPreview(
                        settings: settings,
                        defaultTitleFontSize: defaults.titleFontSize,
                        strings: actions.strings,
                        fontOptions: actions.fontOptions
                    )

                    ReaderFontFamilyPicker(
                        title: actions.strings.font,
                        options: actions.fontOptions,
                        selection: settings.bodyFontId,
                        accessibilityIdentifier: ReaderAccessibilityIdentifiers.fontPicker,
                        onSelectionChange: { newFontId in
                            pageUpdates.fontFamily(newFontId, newFontId)
                            actions.onHeadlineFontChange(newFontId)
                            actions.onBodyFontChange(newFontId)
                        }
                    )

                    sliders
                }
                .padding(.horizontal, 20)
                .padding(.top, 8)
                .padding(.bottom, 24)
            }
            .background(Color(.secondarySystemBackground))
            .navigationTitle(actions.strings.textSettings)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    resetTextSettingsButton
                }
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button {
                        isPresented = false
                    } label: {
                        Text(actions.strings.done).bold()
                    }
                }
            }
        }
        .accessibilityIdentifier(ReaderAccessibilityIdentifiers.textSettingsSheet)
    }

    private var sliders: some View {
        VStack(spacing: 0) {
            ReaderTextSettingSliderRow(
                title: actions.strings.fontSize,
                valueLabel: "\(Int(settings.fontSize))",
                valueAccessibilityIdentifier: ReaderAccessibilityIdentifiers.fontSizeValueLabel,
                value: settings.fontSize,
                scale: ReaderSliderScale(
                    range: 12 ... 40,
                    minimumIcon: "textformat.size.smaller",
                    maximumIcon: "textformat.size.larger"
                ),
                onValueChange: {
                    pageUpdates.fontSize($0)
                    actions.onFontSizeChange($0)
                }
            )

            Divider().padding(.leading, 16)

            ReaderTextSettingSliderRow(
                title: actions.strings.titleFontSize,
                valueLabel: "\(Int(settings.titleFontSize))",
                valueAccessibilityIdentifier: ReaderAccessibilityIdentifiers.titleFontSizeValueLabel,
                value: settings.titleFontSize,
                scale: ReaderSliderScale(
                    range: 16 ... 48,
                    minimumIcon: "textformat.size.smaller",
                    maximumIcon: "textformat.size.larger"
                ),
                onValueChange: {
                    pageUpdates.titleFontSize($0)
                    actions.onTitleFontSizeChange($0)
                }
            )

            Divider().padding(.leading, 16)

            ReaderTextSettingSliderRow(
                title: actions.strings.lineHeight,
                valueLabel: lineHeightLabel(Int(settings.lineHeight)),
                valueAccessibilityIdentifier: ReaderAccessibilityIdentifiers.lineHeightValueLabel,
                value: settings.lineHeight,
                scale: ReaderSliderScale(
                    range: 0 ... 15,
                    minimumIcon: "arrow.down.and.line.horizontal.and.arrow.up",
                    maximumIcon: "arrow.up.and.line.horizontal.and.arrow.down"
                ),
                onValueChange: {
                    pageUpdates.lineHeight($0)
                    actions.onLineHeightChange($0)
                }
            )
        }
        .background(
            Color(.tertiarySystemBackground),
            in: RoundedRectangle(cornerRadius: 20, style: .continuous)
        )
    }

    private var resetTextSettingsButton: some View {
        Button {
            pageUpdates.fontSize(defaults.fontSize)
            pageUpdates.lineHeight(defaults.lineHeight)
            pageUpdates.titleFontSize(defaults.titleFontSize)
            pageUpdates.fontFamily(defaults.bodyFontId, defaults.headlineFontId)
            actions.onFontSizeChange(defaults.fontSize)
            actions.onLineHeightChange(defaults.lineHeight)
            actions.onTitleFontSizeChange(defaults.titleFontSize)
            actions.onHeadlineFontChange(defaults.headlineFontId)
            actions.onBodyFontChange(defaults.bodyFontId)
        } label: {
            Label(actions.strings.resetToDefault, systemImage: "arrow.counterclockwise")
        }
        .disabled(settings == defaults)
        .accessibilityIdentifier(ReaderAccessibilityIdentifiers.textSettingsResetButton)
    }
}

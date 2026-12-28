import FeedFlowKit
import Reader

extension ReaderViewScripts {
    static func feedFlow(isAudioPlaying: Bool) -> ReaderViewScripts {
        ReaderViewScripts(
            fontSize: { readerFontSizeJs(fontSize: Int32($0)) },
            lineHeight: { readerLineHeightJs(step: Int32($0)) },
            lineHeightLabel: { readerLineHeightLabel(step: Int32($0)) },
            fontFamily: { bodyId, headlineId in
                await Task.detached(priority: .userInitiated) {
                    readerFontFamilyJs(
                        bodyFont: ReaderFontFamily.companion.fromStorageName(name: bodyId),
                        headlineFont: ReaderFontFamily.companion.fromStorageName(name: headlineId)
                    )
                }.value
            },
            stateUpdate: "window.feedflowUpdateAudioState?.(\(isAudioPlaying ? "true" : "false"));",
            titleFontSize: { readerTitleFontSizeJs(titleFontSize: Int32($0)) }
        )
    }
}

import FeedFlowKit
import Reader

extension ReaderViewStrings {
    static func feedFlow(strings: FeedFlowStrings) -> ReaderViewStrings {
        ReaderViewStrings(
            share: strings.menuShare,
            addBookmark: strings.menuAddToBookmark,
            removeBookmark: strings.menuRemoveFromBookmark,
            openInArchive: strings.readerModeArchiveButton,
            openComments: strings.menuOpenComments,
            fontSize: strings.readerModeFontSize,
            lineHeight: strings.readerModeLineHeight,
            textSettings: strings.readerModeTextSettings,
            resetToDefault: strings.readerModeResetToDefault,
            done: strings.actionDone,
            previousArticle: strings.previousArticle,
            nextArticle: strings.nextArticle,
            feedContent: strings.readerContentSourceFeed,
            contentUnavailableTitle: strings.readerModeNoContentTitle,
            contentUnavailableMessage: strings.readerModeNoContentMessage,
            ttsListen: strings.readerModeTtsListen,
            ttsStop: strings.readerModeTtsStop,
            ttsPause: strings.audioPause,
            reportArticle: strings.articleReportAction,
            openInBrowser: strings.readerModeFallbackOpenBrowserButton,
            moreOptions: strings.moreOptionsButtonContentDescription,
            font: strings.readerModeFont,
            titleFontSize: strings.readerModeTitleFontSize,
            previewTitle: strings.readerModePreviewTitle,
            previewBody: strings.readerModePreviewBody
        )
    }
}

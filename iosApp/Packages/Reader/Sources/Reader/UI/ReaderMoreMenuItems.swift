import SwiftUI
import UIKit

/// The entries of the reader's More menu, shared by the iOS 26 and the earlier toolbar.
struct ReaderMoreMenuItems: View {
    let actions: ReaderViewActions
    let readerStatus: ReaderStatus
    let isBookmarked: Bool

    var body: some View {
        Button {
            let newBookmarkState = !isBookmarked
            actions.onBookmarkToggle(newBookmarkState)
        } label: {
            Label(
                isBookmarked ? actions.strings.removeBookmark : actions.strings.addBookmark,
                systemImage: isBookmarked ? "bookmark.slash" : "bookmark"
            )
        }
        .accessibilityIdentifier(ReaderAccessibilityIdentifiers.bookmarkButton)

        if actions.hasUrl {
            Button {
                actions.onArchive()
            } label: {
                Label(actions.strings.openInArchive, systemImage: "lock.open")
            }
        }

        if case .extractedContent = readerStatus,
           let onComments = actions.onComments {
            Button {
                onComments()
            } label: {
                Label(actions.strings.openComments, systemImage: "bubble.left")
            }
        }

        if case .extractedContent = readerStatus {
            if let onToggleSpeech = actions.onToggleSpeech {
                Button {
                    onToggleSpeech()
                } label: {
                    Label(
                        speechActionTitle,
                        systemImage: speechActionIcon
                    )
                }
                .accessibilityIdentifier(ReaderAccessibilityIdentifiers.ttsButton)
            }

            Button {
                actions.onFontSizeMenuToggle()
            } label: {
                Label(actions.strings.textSettings, systemImage: "textformat.size")
            }
            .accessibilityIdentifier(ReaderAccessibilityIdentifiers.fontSizeButton)
        }

        if case .extractedContent = readerStatus,
           let onToggleContentSource = actions.onToggleContentSource {
            contentSourceMenuToggle(onToggle: onToggleContentSource)
        }

        if let onReportArticle = actions.onReportArticle {
            Button(action: onReportArticle) {
                Label(actions.strings.reportArticle, systemImage: "exclamationmark.bubble")
            }
            .disabled(actions.isSendingReport)
            .accessibilityIdentifier(ReaderReportAccessibilityIdentifiers.action)
        }
    }

    private func contentSourceMenuToggle(onToggle: @escaping () -> Void) -> some View {
        Toggle(isOn: contentSourceToggleBinding(onToggle: onToggle)) {
            Label {
                Text(actions.strings.feedContent)
            } icon: {
                contentSourceMenuIcon
            }
        }
        .accessibilityIdentifier(ReaderAccessibilityIdentifiers.contentSourceButton)
    }

    private func contentSourceToggleBinding(onToggle: @escaping () -> Void) -> Binding<Bool> {
        Binding(
            get: { actions.isShowingFeedContent },
            set: { _ in onToggle() }
        )
    }

    private var speechActionTitle: String {
        if actions.isPreparingSpeech {
            return actions.strings.ttsStop
        }
        return actions.isSpeechPlaying ? actions.strings.ttsPause : actions.strings.ttsListen
    }

    private var speechActionIcon: String {
        if actions.isPreparingSpeech {
            return "stop.fill"
        }
        return actions.isSpeechPlaying ? "pause.fill" : "headphones"
    }

    @ViewBuilder private var contentSourceMenuIcon: some View {
        if let image = UIImage(systemName: "dot.radiowaves.up.forward")?
            .withTintColor(.label, renderingMode: .alwaysOriginal) {
            Image(uiImage: image)
        } else {
            Image(systemName: "dot.radiowaves.up.forward")
                .foregroundStyle(.primary)
        }
    }
}

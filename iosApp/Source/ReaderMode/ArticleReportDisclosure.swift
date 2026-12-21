import FeedFlowKit
import SwiftUI

struct ArticleReportDisclosure: ViewModifier {
    @Environment(AppState.self)
    private var appState

    let state: ArticleReportUiState?
    let onSend: () -> Void
    let onCancel: () -> Void
    let onDismiss: () -> Void

    func body(content: Content) -> some View {
        content
            .alert(feedFlowStrings.articleReportAction, isPresented: Binding(
                get: { state?.showDisclosure == true },
                set: {
                    if !$0 {
                        onCancel()
                    }
                }
            )) {
                Button(feedFlowStrings.articleReportSend, action: onSend)
                    .accessibilityIdentifier(ReaderReportAccessibilityIdentifiers.send)
                Button(feedFlowStrings.cancelButton, role: .cancel, action: onCancel)
                    .accessibilityIdentifier(ReaderReportAccessibilityIdentifiers.cancel)
            } message: {
                Text(feedFlowStrings.articleReportDisclosure)
            }
            .onChange(of: state?.message) { _, message in
                guard let message, let title = resultTitle(for: message) else { return }
                appState.snackbarQueue.append(
                    SnackbarData(title: title, subtitle: nil, showBanner: true)
                )
                onDismiss()
            }
    }

    private func resultTitle(for message: ArticleReportMessage) -> String? {
        switch message {
        case .sending: return nil
        case .sent: return feedFlowStrings.articleReportSent
        case .failed: return feedFlowStrings.articleReportFailed
        }
    }
}

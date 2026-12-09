import Foundation
import SwiftUI

extension View {
    func websiteVerificationExplanation(
        url: String?,
        identity: String? = nil,
        readerHint: Bool = false,
        onCancel: @escaping () -> Void = {},
        onConfirm: @escaping () -> Void
    ) -> some View {
        modifier(
            WebsiteVerificationExplanationModifier(
                url: url,
                identity: identity,
                readerHint: readerHint,
                onCancel: onCancel,
                onConfirm: onConfirm
            )
        )
    }
}

private struct WebsiteVerificationExplanationModifier: ViewModifier {
    let url: String?
    let identity: String?
    let readerHint: Bool
    let onCancel: () -> Void
    let onConfirm: () -> Void

    @State private var activeExplanation: WebsiteVerificationExplanationItem?
    @State private var lastPresentedIdentity: String?

    private var explanation: WebsiteVerificationExplanationItem? {
        url.map { WebsiteVerificationExplanationItem(url: $0, id: identity ?? $0) }
    }

    func body(content: Content) -> some View {
        content
            .onChange(of: explanation, initial: true) { _, newExplanation in
                guard let newExplanation else {
                    lastPresentedIdentity = nil
                    activeExplanation = nil
                    return
                }
                guard lastPresentedIdentity != newExplanation.id else { return }
                lastPresentedIdentity = newExplanation.id
                activeExplanation = newExplanation
            }
            .background(
                WebsiteVerificationAlertHost(
                    item: $activeExplanation,
                    readerHint: readerHint,
                    onCancel: onCancel,
                    onConfirm: onConfirm
                )
            )
    }
}

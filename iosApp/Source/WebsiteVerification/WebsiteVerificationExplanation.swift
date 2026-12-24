import Foundation
import SwiftUI

extension View {
    func websiteVerificationExplanation(
        url: String?,
        identity: String? = nil,
        feedLabel: String? = nil,
        hint: String? = nil,
        onCancel: @escaping () -> Void = {},
        onConfirm: @escaping () -> Void
    ) -> some View {
        modifier(
            WebsiteVerificationExplanationModifier(
                url: url,
                identity: identity,
                feedLabel: feedLabel,
                hint: hint,
                onCancel: onCancel,
                onConfirm: onConfirm
            )
        )
    }
}

private struct WebsiteVerificationExplanationModifier: ViewModifier {
    let url: String?
    let identity: String?
    let feedLabel: String?
    let hint: String?
    let onCancel: () -> Void
    let onConfirm: () -> Void

    @State private var activeExplanation: WebsiteVerificationExplanationItem?
    @State private var lastPresentedIdentity: String?

    private var explanation: WebsiteVerificationExplanationItem? {
        url.map { WebsiteVerificationExplanationItem(url: $0, id: identity ?? $0, feedLabel: feedLabel) }
    }

    func body(content: Content) -> some View {
        content
            .onChange(of: explanation, initial: true) { _, newExplanation in
                guard let newExplanation else {
                    lastPresentedIdentity = nil
                    activeExplanation = nil
                    return
                }
                guard lastPresentedIdentity != newExplanation.id else {
                    if activeExplanation != nil {
                        activeExplanation = newExplanation
                    }
                    return
                }
                lastPresentedIdentity = newExplanation.id
                activeExplanation = newExplanation
            }
            .background(
                WebsiteVerificationAlertHost(
                    item: $activeExplanation,
                    hint: hint,
                    onCancel: onCancel,
                    onConfirm: onConfirm
                )
            )
    }
}

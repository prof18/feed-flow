import FeedFlowKit
import SwiftUI

struct MarkAllReadConfirmations: ViewModifier {
    @Binding var pendingAction: MarkAllReadAction?
    let onMarkAllAboveAsRead: (String) -> Void
    let onMarkAllBelowAsRead: (String) -> Void

    private var isAbovePresented: Binding<Bool> {
        Binding(
            get: {
                if case .above = pendingAction {
                    return true
                } else {
                    return false
                }
            },
            set: {
                if !$0 {
                    pendingAction = nil
                }
            }
        )
    }

    private var isBelowPresented: Binding<Bool> {
        Binding(
            get: {
                if case .below = pendingAction {
                    return true
                } else {
                    return false
                }
            },
            set: {
                if !$0 {
                    pendingAction = nil
                }
            }
        )
    }

    func body(content: Content) -> some View {
        content
            .confirmationDialog(
                title: feedFlowStrings.markAllAboveAsReadConfirmationTitle,
                message: feedFlowStrings.markAllAboveAsReadConfirmationMessage,
                confirmLabel: feedFlowStrings.menuMarkAsRead,
                isPresented: isAbovePresented,
                onConfirm: {
                    if case let .above(feedItemId) = pendingAction {
                        onMarkAllAboveAsRead(feedItemId)
                    }
                }
            )
            .confirmationDialog(
                title: feedFlowStrings.markAllBelowAsReadConfirmationTitle,
                message: feedFlowStrings.markAllBelowAsReadConfirmationMessage,
                confirmLabel: feedFlowStrings.menuMarkAsRead,
                isPresented: isBelowPresented,
                onConfirm: {
                    if case let .below(feedItemId) = pendingAction {
                        onMarkAllBelowAsRead(feedItemId)
                    }
                }
            )
    }
}

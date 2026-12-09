import SwiftUI

struct WebsiteVerificationAlertHost: UIViewControllerRepresentable {
    @Binding var item: WebsiteVerificationExplanationItem?
    let readerHint: Bool
    let onCancel: () -> Void
    let onConfirm: () -> Void

    func makeCoordinator() -> WebsiteVerificationAlertPresenter {
        WebsiteVerificationAlertPresenter()
    }

    func makeUIViewController(context: Context) -> WebsiteVerificationAlertAnchorController {
        let controller = WebsiteVerificationAlertAnchorController()
        let presenter = context.coordinator
        controller.onAppear = { [weak presenter] in presenter?.anchorDidAppear() }
        return controller
    }

    func updateUIViewController(_ controller: WebsiteVerificationAlertAnchorController, context: Context) {
        let presenter = context.coordinator
        presenter.readerHint = readerHint
        presenter.onCancel = onCancel
        presenter.onConfirm = onConfirm
        presenter.onDismissedByUser = { item = nil }
        presenter.update(item: item, anchor: controller)
    }

    static func dismantleUIViewController(
        _: WebsiteVerificationAlertAnchorController,
        coordinator: WebsiteVerificationAlertPresenter
    ) {
        coordinator.dismantle()
    }
}

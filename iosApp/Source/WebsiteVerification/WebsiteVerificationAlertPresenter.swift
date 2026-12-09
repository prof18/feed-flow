import UIKit

/// Presents the website check explanation with UIKit, so a request to hide it that arrives
/// while it is still appearing (or disappearing) runs once that transition completes.
/// SwiftUI's `.alert` drops such a dismissal and leaves the alert on screen.
@MainActor
final class WebsiteVerificationAlertPresenter {
    var readerHint = false
    var onCancel: () -> Void = {}
    var onConfirm: () -> Void = {}
    var onDismissedByUser: () -> Void = {}

    private weak var anchor: UIViewController?
    private var desiredItem: WebsiteVerificationExplanationItem?
    private var alert: UIAlertController?
    private var shownID: String?
    private var isTransitioning = false

    func update(item: WebsiteVerificationExplanationItem?, anchor: UIViewController) {
        self.anchor = anchor
        desiredItem = item
        reconcile()
    }

    func anchorDidAppear() {
        reconcile()
    }

    /// The view is gone: hide the alert, after its presentation finishes if it is still appearing.
    /// The transition completions hold the presenter until then.
    func dismantle() {
        desiredItem = nil
        reconcile()
    }

    private func reconcile() {
        guard !isTransitioning else { return }

        if let alert, alert.presentingViewController == nil {
            // UIKit removed it without an action, for example along with the sheet below it.
            self.alert = nil
            shownID = nil
        }

        if let alert {
            guard desiredItem?.id != shownID else { return }
            isTransitioning = true
            alert.dismiss(animated: true) {
                self.alert = nil
                self.shownID = nil
                self.isTransitioning = false
                self.reconcile()
            }
            return
        }

        guard let desiredItem,
              let presenter = anchor?.view.window?.rootViewController?.topmostPresented
        else { return }

        let controller = makeAlert(for: desiredItem)
        alert = controller
        shownID = desiredItem.id
        isTransitioning = true
        presenter.present(controller, animated: true) {
            self.isTransitioning = false
            self.reconcile()
        }
        guard controller.presentingViewController == nil else { return }

        // UIKit refused the presentation, for example while another one is still running,
        // and never calls the completion. Try again once that transition ends.
        alert = nil
        shownID = nil
        isTransitioning = false
        presenter.transitionCoordinator?.animate(alongsideTransition: nil) { [weak self] _ in
            self?.reconcile()
        }
    }

    private func makeAlert(for item: WebsiteVerificationExplanationItem) -> UIAlertController {
        let host = URL(string: item.url)?.host ?? item.url
        let readerOptions = readerHint
            ? "\n\n\(feedFlowStrings.readerVerificationContentOptions)"
            : ""
        let message = "\(host)\n\n\(feedFlowStrings.feedVerificationExplanationBody)\(readerOptions)"

        let controller = UIAlertController(
            title: feedFlowStrings.feedVerificationExplanationTitle,
            message: message,
            preferredStyle: .alert
        )
        controller.addAction(UIAlertAction(title: feedFlowStrings.cancelButton, style: .cancel) { [weak self] _ in
            self?.userDismissed()
            self?.onCancel()
        })
        controller.addAction(
            UIAlertAction(title: feedFlowStrings.feedVerificationOpenWebsite, style: .default) { [weak self] _ in
                self?.userDismissed()
                self?.onConfirm()
            }
        )
        return controller
    }

    private func userDismissed() {
        alert = nil
        shownID = nil
        desiredItem = nil
        onDismissedByUser()
    }
}

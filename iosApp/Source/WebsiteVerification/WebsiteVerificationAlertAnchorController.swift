import UIKit

/// Invisible controller that places the website check alert in the window of the view it is attached to.
final class WebsiteVerificationAlertAnchorController: UIViewController {
    var onAppear: () -> Void = {}

    override func loadView() {
        let view = UIView()
        view.isUserInteractionEnabled = false
        view.backgroundColor = .clear
        self.view = view
    }

    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        onAppear()
    }
}

import SwiftUI
import Testing
import UIKit

@MainActor
struct SnackbarPresentationSurfaceTests {
    /// In the background, SwiftUI can update a sheet without the environment of the view that presented it.
    @Test
    func sheetRootRendersWithoutInheritedAppState() {
        let appState = AppState()
        var contentAppState: AppState?
        let host = UIHostingController(
            rootView: AppStateReader { contentAppState = $0 }
                .snackbarPresentationSurface(in: appState)
        )
        let window = UIWindow(frame: CGRect(x: 0, y: 0, width: 320, height: 480))
        window.rootViewController = host
        window.isHidden = false
        host.view.layoutIfNeeded()

        #expect(contentAppState === appState)
    }
}

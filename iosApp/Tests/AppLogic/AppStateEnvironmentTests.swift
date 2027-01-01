import SwiftUI
import Testing
import UIKit

@MainActor
struct AppStateEnvironmentTests {
    init() {
        MissingEnvironmentObjectReports.names = []
    }

    @Test
    func missingAppStateFallsBackAndIsReported() {
        var readAppState: AppState?

        render(AppStateKeyPathReader { readAppState = $0 })

        #expect(readAppState === AppState.missing)
        #expect(MissingEnvironmentObjectReports.names == ["AppState"])
    }

    @Test
    func injectedAppStateIsReadWithoutAReport() {
        let appState = AppState()
        var readAppState: AppState?

        render(AppStateKeyPathReader { readAppState = $0 }.environment(appState))

        #expect(readAppState === appState)
        #expect(MissingEnvironmentObjectReports.names.isEmpty)
    }

    private func render(_ view: some View) {
        let window = UIWindow(frame: CGRect(x: 0, y: 0, width: 320, height: 480))
        window.rootViewController = UIHostingController(rootView: view)
        window.isHidden = false
        window.rootViewController?.view.layoutIfNeeded()
    }
}

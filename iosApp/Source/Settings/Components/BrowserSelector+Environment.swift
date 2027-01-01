import SwiftUI

extension BrowserSelector {
    /// Needs Koin: don't read it before `startKoin`.
    static let shared = BrowserSelector()
}

@MainActor
extension EnvironmentValues {
    var browserSelector: BrowserSelector {
        if let browserSelector = self[BrowserSelector.self] {
            return browserSelector
        }
        reportMissingEnvironmentObject("BrowserSelector")
        return .shared
    }
}

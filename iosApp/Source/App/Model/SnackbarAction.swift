import Foundation

struct SnackbarAction {
    let label: String
    let accessibilityIdentifier: String?
    let isOnNewLine: Bool
    let handler: @MainActor () -> Void

    init(
        label: String,
        accessibilityIdentifier: String? = nil,
        isOnNewLine: Bool = false,
        handler: @escaping @MainActor () -> Void
    ) {
        self.label = label
        self.accessibilityIdentifier = accessibilityIdentifier
        self.isOnNewLine = isOnNewLine
        self.handler = handler
    }
}

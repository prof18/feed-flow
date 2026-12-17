import Foundation

struct ServerLoginDraft {
    let hasServerUrl: Bool
    var serverUrl = ""
    var username = ""
    var password = ""

    var firstMissingField: ServerLoginFormField? {
        [.serverUrl, .username, .password].first(where: isMissing)
    }

    func isMissing(_ field: ServerLoginFormField) -> Bool {
        switch field {
        case .serverUrl: hasServerUrl && serverUrl.isBlank
        case .username: username.isBlank
        case .password: password.isBlank
        }
    }
}

private extension String {
    var isBlank: Bool {
        trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }
}

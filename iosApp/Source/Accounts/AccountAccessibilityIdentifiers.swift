enum AccountAccessibilityIdentifiers {
    static let serverUrlInput = "account_server_url_input"
    static let usernameInput = "account_username_input"
    static let passwordInput = "account_password_input"
    static let passwordVisibility = "account_password_visibility"
    static let connectButton = "account_connect_button"
    static let connectedMessage = "account_connected_message"
    static let signedInLabel = "account_signed_in_label"
    static let lastSyncLabel = "account_last_sync_label"
    static let disconnectButton = "account_disconnect_button"
    static let disconnectConfirmButton = "account_disconnect_confirm_button"

    static func provider(_ id: String) -> String {
        "accounts_provider_\(id)"
    }
}

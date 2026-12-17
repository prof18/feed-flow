import FeedFlowKit
import SwiftUI

/// The login form of the services that own their feeds. A nil `serverUrlHint` means no Server URL field.
struct ServerLoginForm: View {
    @State private var draft: ServerLoginDraft
    @State private var isPasswordVisible = false
    @State private var showRequiredMessages = false
    @State private var showReplaceWarning = false
    @FocusState private var focusedField: ServerLoginFormField?

    let serverUrlHint: String?
    let usernameHint: String?
    let isUsernameEmail: Bool
    let passwordHint: String
    let isLoginLoading: Bool
    let hasLocalSubscriptions: Bool
    let errorMessage: String?
    let errorField: ServerLoginField?
    let onErrorEdited: () -> Void
    let onLoginClick: (_ serverUrl: String, _ username: String, _ password: String) -> Void

    init(
        serverUrlHint: String? = nil,
        usernameHint: String? = nil,
        isUsernameEmail: Bool,
        passwordHint: String,
        isLoginLoading: Bool,
        hasLocalSubscriptions: Bool,
        errorMessage: String?,
        errorField: ServerLoginField?,
        onErrorEdited: @escaping () -> Void,
        onLoginClick: @escaping (_ serverUrl: String, _ username: String, _ password: String) -> Void
    ) {
        _draft = State(initialValue: ServerLoginDraft(hasServerUrl: serverUrlHint != nil))
        self.serverUrlHint = serverUrlHint
        self.usernameHint = usernameHint
        self.isUsernameEmail = isUsernameEmail
        self.passwordHint = passwordHint
        self.isLoginLoading = isLoginLoading
        self.hasLocalSubscriptions = hasLocalSubscriptions
        self.errorMessage = errorMessage
        self.errorField = errorField
        self.onErrorEdited = onErrorEdited
        self.onLoginClick = onLoginClick
    }

    var body: some View {
        Form {
            if let serverUrlHint {
                serverUrlSection(hint: serverUrlHint)
            }
            usernameSection
            passwordSection

            if let errorMessage, errorField == nil {
                Section {
                    Text(errorMessage)
                        .font(.footnote)
                        .foregroundStyle(.red)
                }
            }

            ServerAccountConnectSection(
                showConfirmation: $showReplaceWarning,
                isLoginLoading: isLoginLoading,
                hasLocalSubscriptions: hasLocalSubscriptions,
                onConnectClick: requestConnect,
                onConfirm: submit
            )
        }
        .scrollContentBackground(.hidden)
        .scrollDismissesKeyboard(.interactively)
        .background(Color.secondaryBackgroundColor)
        .onChange(of: draft.serverUrl) { onFieldEdited(.serverUrl) }
        .onChange(of: draft.username) { onFieldEdited(.credentials) }
        .onChange(of: draft.password) { onFieldEdited(.credentials) }
        .onChange(of: errorMessage) { _, message in
            if let message {
                AccessibilityNotification.Announcement(message).post()
            }
        }
    }

    private func serverUrlSection(hint: String) -> some View {
        Section(
            content: {
                TextField(feedFlowStrings.accountTextFieldServerUrl, text: $draft.serverUrl)
                    .textContentType(.URL)
                    .keyboardType(.URL)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .focused($focusedField, equals: .serverUrl)
                    .submitLabel(.next)
                    .onSubmit { focusedField = .username }
                    .disabled(isLoginLoading)
                    .accessibilityIdentifier(AccountAccessibilityIdentifiers.serverUrlInput)
            },
            header: {
                Text(feedFlowStrings.accountTextFieldServerUrl)
            },
            footer: {
                footer(
                    error: requiredMessage(feedFlowStrings.desktopAccountServerRequired, for: .serverUrl)
                        ?? (errorField == .serverUrl ? errorMessage : nil),
                    hint: hint
                )
            }
        )
    }

    private var usernameSection: some View {
        Section(
            content: {
                TextField(feedFlowStrings.accountTextFieldUsername, text: $draft.username)
                    .textContentType(.username)
                    .keyboardType(isUsernameEmail ? .emailAddress : .default)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .focused($focusedField, equals: .username)
                    .submitLabel(.next)
                    .onSubmit { focusedField = .password }
                    .disabled(isLoginLoading)
                    .accessibilityIdentifier(AccountAccessibilityIdentifiers.usernameInput)
            },
            header: {
                Text(feedFlowStrings.accountTextFieldUsername)
            },
            footer: {
                footer(
                    error: requiredMessage(feedFlowStrings.desktopAccountUsernameRequired, for: .username),
                    hint: usernameHint
                )
            }
        )
    }

    private var passwordSection: some View {
        Section(
            content: {
                HStack {
                    Group {
                        if isPasswordVisible {
                            TextField(feedFlowStrings.accountTextFieldPassword, text: $draft.password)
                        } else {
                            SecureField(feedFlowStrings.accountTextFieldPassword, text: $draft.password)
                        }
                    }
                    .textContentType(.password)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .focused($focusedField, equals: .password)
                    .submitLabel(.go)
                    .onSubmit(requestConnect)
                    .disabled(isLoginLoading)
                    .accessibilityIdentifier(AccountAccessibilityIdentifiers.passwordInput)

                    Button(
                        action: { isPasswordVisible.toggle() },
                        label: {
                            Image(systemName: isPasswordVisible ? "eye.fill" : "eye.slash.fill")
                                .foregroundColor(.gray)
                        }
                    )
                    .accessibilityLabel(
                        isPasswordVisible
                            ? feedFlowStrings.desktopAccountHidePassword
                            : feedFlowStrings.desktopAccountShowPassword
                    )
                    .accessibilityIdentifier(AccountAccessibilityIdentifiers.passwordVisibility)
                }
            },
            header: {
                Text(feedFlowStrings.accountTextFieldPassword)
            },
            footer: {
                footer(
                    error: requiredMessage(feedFlowStrings.desktopAccountPasswordRequired, for: .password)
                        ?? (errorField == .credentials ? errorMessage : nil),
                    hint: passwordHint
                )
            }
        )
    }

    @ViewBuilder
    private func footer(error: String?, hint: String?) -> some View {
        if let error {
            Text(error)
                .foregroundStyle(.red)
                .font(.caption)
        } else if let hint {
            Text(hint)
                .foregroundColor(.gray)
                .font(.caption)
        }
    }

    private func requiredMessage(_ message: String, for field: ServerLoginFormField) -> String? {
        showRequiredMessages && draft.isMissing(field) ? message : nil
    }

    private func requestConnect() {
        guard !isLoginLoading else { return }

        showRequiredMessages = true
        if let missingField = draft.firstMissingField {
            focusedField = missingField
        } else if hasLocalSubscriptions {
            showReplaceWarning = true
        } else {
            submit()
        }
    }

    private func submit() {
        focusedField = nil
        onLoginClick(draft.serverUrl, draft.username, draft.password)
    }

    private func onFieldEdited(_ field: ServerLoginField) {
        if errorMessage != nil, errorField == nil || errorField == field {
            onErrorEdited()
        }
    }
}

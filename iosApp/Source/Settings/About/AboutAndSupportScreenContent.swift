import FeedFlowKit
import SwiftUI

struct AboutAndSupportScreenContent: View {
    @Binding var isCrashReportingEnabled: Bool
    @Environment(\.dismiss) 
    private var dismiss
    
    let openURL: OpenURLAction
    let appState: AppState

    private let feedFlowStrings = Deps.shared.getStrings()

    var body: some View {
        Form {
            Section {
                Button(
                    action: {
                        let subject = feedFlowStrings.issueContentTitle
                        let content = feedFlowStrings.issueContentTemplate

                        let reporter = Deps.shared.getUserFeedbackReporter()
                        if let url = URL(string: reporter.getEmailUrl(subject: subject, content: content)) {
                            openURL(url) { accepted in
                                if !accepted {
                                    UIPasteboard.general.string = reporter.supportEmail
                                    appState.snackbarQueue.append(
                                        SnackbarData(
                                            title: feedFlowStrings.reportIssueEmailCopied,
                                            subtitle: nil,
                                            showBanner: true
                                        )
                                    )
                                }
                            }
                        }
                    },
                    label: {
                        Label(feedFlowStrings.reportIssueButton, systemImage: "ladybug")
                    }
                )

                SettingToggleItem(
                    isOn: $isCrashReportingEnabled,
                    title: feedFlowStrings.settingsCrashReporting,
                    systemImage: "exclamationmark.bubble.fill"
                )

                Button {
                    let faqUrl = Websites.shared.faqUrl(languageCode: Locale.current.language.languageCode?.identifier)
                    if let url = URL(string: faqUrl) {
                        dismiss()
                        appState.openInAppBrowser(url: url)
                    }
                } label: {
                    Label(feedFlowStrings.aboutMenuFaq, systemImage: "questionmark")
                }

                NavigationLink(destination: AboutScreen()) {
                    Label(feedFlowStrings.aboutButton, systemImage: "info.circle")
                }
            }
        }
        .scrollContentBackground(.hidden)
        .background(Color.secondaryBackgroundColor)
    }
}

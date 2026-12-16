import FeedFlowKit
import RevenueCat
import RevenueCatUI
import SwiftUI

struct SupportPaywallScreen: View {
    @Environment(\.dismiss)
    private var dismiss
    @State private var isShowingPurchaseThankYou = false
    @State private var paywallState: SupportPaywallState = .loading
    @State private var loadAttempt = 0

    private let feedFlowStrings = Deps.shared.getStrings()

    var body: some View {
        Group {
            switch paywallState {
            case .loading:
                ProgressView()
                    .controlSize(.large)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            case let .ready(offering):
                PaywallView(offering: offering)
                    .onPurchaseCompleted { _ in
                        isShowingPurchaseThankYou = true
                    }
            case .unavailable:
                ContentUnavailableView {
                    Label(feedFlowStrings.supportTipsUnavailableTitle, systemImage: "exclamationmark.triangle")
                } description: {
                    Text(feedFlowStrings.supportTipsUnavailableMessage)
                } actions: {
                    Button(feedFlowStrings.retryButton) {
                        paywallState = .loading
                        loadAttempt += 1
                    }
                }
            }
        }
        .navigationTitle(Text(feedFlowStrings.supportPaywallTitle))
        .navigationBarTitleDisplayMode(.inline)
        .alert(
            feedFlowStrings.supportPurchaseThankYouTitle,
            isPresented: $isShowingPurchaseThankYou
        ) {
            Button(feedFlowStrings.actionDone) {
                dismiss()
            }
        } message: {
            Text(feedFlowStrings.supportPurchaseThankYouMessage)
        }
        .task(id: loadAttempt) {
            await loadOffering()
        }
    }

    private func loadOffering() async {
        do {
            let offerings = try await Purchases.shared.offerings()
            guard !Task.isCancelled else {
                return
            }
            if let offering = offerings.current {
                paywallState = .ready(offering)
            } else {
                logFailure("No current offering")
                paywallState = .unavailable
            }
        } catch {
            guard !Task.isCancelled else {
                return
            }
            logFailure("\(error as NSError)")
            paywallState = .unavailable
        }
    }

    private func logFailure(_ reason: String) {
        Deps.shared.getLogger(tag: "SupportPaywall").e(messageString: "Support tips unavailable: \(reason)")
    }
}

private enum SupportPaywallState {
    case loading
    case ready(Offering)
    case unavailable
}

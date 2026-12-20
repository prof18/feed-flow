import FeedFlowKit

extension VerificationFailure {
    var message: String {
        switch self {
        case .saveFailed:
            feedFlowStrings.feedVerificationSaveFailed
        case .browserStopped:
            feedFlowStrings.feedVerificationBrowserFailed
        case .unsupported:
            feedFlowStrings.feedVerificationUnsupported
        default:
            feedFlowStrings.feedVerificationFailed
        }
    }
}

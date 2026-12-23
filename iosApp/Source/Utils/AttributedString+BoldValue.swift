import FeedFlowKit
import Foundation

extension AttributedString {
    /// A localized sentence with only its value in bold.
    init(boldValue value: String, in sentence: @escaping (String) -> String) {
        self.init(sentence(value))
        if let start = SentenceValueKt.valueStartIn(sentence: sentence)?.intValue,
           let range = Range(NSRange(location: start, length: value.utf16.count), in: self) {
            self[range].inlinePresentationIntent = .stronglyEmphasized
        }
    }
}

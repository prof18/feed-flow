import FeedFlowKit
import Foundation
import Testing

struct BoldValueTests {
    @Test func onlyTheValueIsBold() {
        // The username repeats a word of the sentence, and the emoji is longer in UTF-16 than in characters.
        let text = AttributedString(boldValue: "in", in: { "👤 Signed in as \($0)!" })

        let bold = text.runs
            .filter { $0.inlinePresentationIntent == .stronglyEmphasized }
            .map { run in
                (before: String(text[..<run.range.lowerBound].characters), value: String(text[run.range].characters))
            }
        #expect(String(text.characters) == "👤 Signed in as in!")
        #expect(bold.map(\.before) == ["👤 Signed in as "])
        #expect(bold.map(\.value) == ["in"])
    }
}

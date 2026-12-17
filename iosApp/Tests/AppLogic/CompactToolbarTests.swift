import XCTest

final class CompactToolbarTests: XCTestCase {
    func testSearchMovesIntoTheMenuOnlyInAWindowTooNarrowForBothButtons() {
        XCTAssertTrue(mergesSearchIntoMenu(hasWindowControls: true, windowWidth: 438, headerWidth: 148))
        XCTAssertFalse(mergesSearchIntoMenu(hasWindowControls: true, windowWidth: 449, headerWidth: 148))
        XCTAssertFalse(mergesSearchIntoMenu(hasWindowControls: false, windowWidth: 375, headerWidth: 148))
    }

    func testTheWiderTitleAtAccessibilityTextSizesNeedsAWiderWindow() {
        XCTAssertTrue(mergesSearchIntoMenu(hasWindowControls: true, windowWidth: 449, headerWidth: 204))
        XCTAssertFalse(mergesSearchIntoMenu(hasWindowControls: true, windowWidth: 506, headerWidth: 204))
    }
}

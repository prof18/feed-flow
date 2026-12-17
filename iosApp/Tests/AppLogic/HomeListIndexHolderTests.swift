import FeedFlowKit
import Foundation
import XCTest

final class HomeListIndexHolderTests: XCTestCase {
    func testReportsOnlyTheRowsCurrentlyOnScreen() {
        let holder = HomeListIndexHolder(fakeHomeViewModel: true)

        holder.visibleItemsChanged([
            VisibleFeedItemSnapshot(id: "a", index: 0),
            VisibleFeedItemSnapshot(id: "b", index: 1),
        ])

        XCTAssertTrue(holder.isVisible(id: "b"))
        XCTAssertFalse(holder.isVisible(id: "z"))
    }

    func testClearingForgetsTheVisibleRows() {
        let holder = HomeListIndexHolder(fakeHomeViewModel: true)
        holder.visibleItemsChanged([VisibleFeedItemSnapshot(id: "a", index: 0)])

        holder.clear()

        XCTAssertFalse(holder.isVisible(id: "a"))
    }

    func testListIsAwayFromTopOnlyWhenTheFirstRowsHaveScrolledOff() {
        let holder = HomeListIndexHolder(fakeHomeViewModel: true)

        // A tall screen at the top of the list also shows the later rows.
        holder.visibleItemsChanged((0 ... 6).map { VisibleFeedItemSnapshot(id: "\($0)", index: $0) })
        XCTAssertFalse(holder.isAwayFromTop)

        holder.visibleItemsChanged((4 ... 9).map { VisibleFeedItemSnapshot(id: "\($0)", index: $0) })
        XCTAssertTrue(holder.isAwayFromTop)

        holder.clear()
        XCTAssertFalse(holder.isAwayFromTop)
    }
}

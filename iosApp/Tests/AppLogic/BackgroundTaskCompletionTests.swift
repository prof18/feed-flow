import Foundation
import XCTest

final class BackgroundTaskCompletionTests: XCTestCase {
    func testCompletesOnlyOnce() {
        // Safe: finish calls the completion on the test's own thread, and expiry finds it already completed.
        nonisolated(unsafe) var results: [Bool] = []
        let completion = BackgroundTaskCompletion { results.append($0) }

        completion.finish(success: true)
        completion.finish(success: false)

        XCTAssertEqual(results, [true])
    }

    func testExpiryWaitsForTheWorkToUnwindBeforeCompleting() {
        // Safe: finish calls the completion on the test's own thread, and expiry finds it already completed.
        nonisolated(unsafe) var results: [Bool] = []
        let completion = BackgroundTaskCompletion { results.append($0) }
        let queue = DispatchQueue(label: "expiry")

        completion.finishAfterGracePeriod(seconds: 0.5, queue: queue)

        XCTAssertEqual(results, [])
        completion.finish(success: false)
        queue.sync {}
        XCTAssertEqual(results, [false])
    }

    func testExpiryCompletesTheTaskWhenTheWorkNeverUnwinds() {
        let completed = expectation(description: "completed")
        let completion = BackgroundTaskCompletion { success in
            XCTAssertFalse(success)
            completed.fulfill()
        }

        completion.finishAfterGracePeriod(seconds: 0.05, queue: .global())

        wait(for: [completed], timeout: 1)
    }
}

import FeedFlowKit
import UserNotifications
import XCTest

final class IOSNotifierTests: XCTestCase {
    private var requests: [UNNotificationRequest] = []

    func testALaterSyncReusesTheIdentifierOfTheSameFeed() {
        let notifier = makeNotifier(mode: .feedSource)

        _ = notifier.showNewArticlesNotification(feedSourcesToNotify: [source("a"), source("b")])
        _ = notifier.showNewArticlesNotification(feedSourcesToNotify: [source("a"), source("b")])

        XCTAssertEqual(
            requests.map(\.identifier),
            ["feed-source-a", "feed-source-b", "feed-source-a", "feed-source-b"]
        )
    }

    func testALaterSyncReusesTheIdentifierOfTheSameCategory() {
        let notifier = makeNotifier(mode: .category)

        _ = notifier.showNewArticlesNotification(feedSourcesToNotify: [source("a", categoryId: "news")])
        _ = notifier.showNewArticlesNotification(feedSourcesToNotify: [source("b", categoryId: "news")])
        _ = notifier.showNewArticlesNotification(feedSourcesToNotify: [source("c", categoryId: nil)])

        XCTAssertEqual(requests.map(\.identifier), ["category-news", "category-news", "uncategorized"])
    }

    func testALaterSyncReusesTheIdentifierOfTheGroupedNotification() {
        let notifier = makeNotifier(mode: .grouped)

        _ = notifier.showNewArticlesNotification(feedSourcesToNotify: [source("a")])
        _ = notifier.showNewArticlesNotification(feedSourcesToNotify: [source("b")])

        XCTAssertEqual(requests.map(\.identifier), ["grouped", "grouped"])
    }

    func testTheTagStillTravelsInTheUserInfo() {
        let notifier = makeNotifier(mode: .feedSource)

        _ = notifier.showNewArticlesNotification(feedSourcesToNotify: [source("a")])

        let userInfo = requests.first?.content.userInfo
        XCTAssertEqual(userInfo?[NotificationTag.shared.USER_INFO_KEY] as? String, "feed-source-a")
        XCTAssertEqual(userInfo?["url"] as? String, "feedflow://feedsourcefilter/a")
    }

    private func makeNotifier(mode: NotificationMode) -> IOSNotifier {
        IOSNotifier(
            strings: { EnFeedFlowStringsKt.EnFeedFlowStrings },
            notificationMode: { mode },
            add: { self.requests.append($0) }
        )
    }

    private func source(_ id: String, categoryId: String? = "category") -> FeedSourceToNotify {
        FeedSourceToNotify(
            feedSourceId: id,
            feedSourceTitle: "Source \(id)",
            categoryId: categoryId,
            categoryTitle: categoryId.map { "Category \($0)" }
        )
    }
}

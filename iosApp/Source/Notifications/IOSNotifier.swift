import FeedFlowKit
import Foundation
import UserNotifications

class IOSNotifier: Notifier {
    private let strings: () -> FeedFlowStrings
    private let notificationMode: () -> NotificationMode
    private let add: (UNNotificationRequest) -> Void

    init(
        // A closure because the strings come from Koin, which starts after the notifier is created.
        strings: @escaping () -> FeedFlowStrings,
        notificationMode: @escaping () -> NotificationMode = {
            Deps.shared.getSettingsRepository().getNotificationMode()
        },
        add: @escaping (UNNotificationRequest) -> Void = { request in
            UNUserNotificationCenter.current().add(request) { error in
                if let error {
                    print("IOSNotifier: error scheduling notification: \(error.localizedDescription)")
                }
            }
        }
    ) {
        self.strings = strings
        self.notificationMode = notificationMode
        self.add = add
    }

    func showNewArticlesNotification(feedSourcesToNotify: [FeedSourceToNotify]) -> Bool {
        guard !feedSourcesToNotify.isEmpty else { return false }

        let mode = notificationMode()
        let feedFlowStrings = strings()
        let tags = NotificationTag.shared

        switch mode {
        case .article:
            return false

        case .feedSource:
            for source in feedSourcesToNotify {
                scheduleNotification(
                    tag: tags.forFeedSource(feedSourceId: source.feedSourceId),
                    title: feedFlowStrings.newArticlesNotificationTitle,
                    body: source.feedSourceTitle,
                    url: "feedflow://feedsourcefilter/\(source.feedSourceId)"
                )
            }

        case .category:
            // Grouped by id, not title: two categories can share a title, and the tag a
            // notification carries decides which category's read state retires it.
            let grouped = Dictionary(grouping: feedSourcesToNotify) { $0.categoryId }
            for (categoryId, sources) in grouped {
                let categoryTitle = sources.first?.categoryTitle
                let body: String
                if let categoryTitle {
                    body = feedFlowStrings.notificationCategoryBody(categoryTitle)
                } else {
                    body = feedFlowStrings.notificationGroupedBody
                }
                let url = categoryId.map { "feedflow://category/\($0)" }
                scheduleNotification(
                    tag: tags.forCategory(categoryId: categoryId),
                    title: feedFlowStrings.newArticlesNotificationTitle,
                    body: body,
                    url: url
                )
            }

        case .grouped:
            scheduleNotification(
                tag: tags.GROUPED,
                title: feedFlowStrings.newArticlesNotificationTitle,
                body: feedFlowStrings.notificationGroupedBody,
                url: nil
            )
        }

        return true
    }

    private func scheduleNotification(tag: String, title: String, body: String, url: String?) {
        let content = UNMutableNotificationContent()
        content.title = title
        content.body = body
        content.sound = .default
        var userInfo: [String: Any] = [NotificationTag.shared.USER_INFO_KEY: tag]
        if let url {
            userInfo["url"] = url
        }
        content.userInfo = userInfo

        let trigger = UNTimeIntervalNotificationTrigger(timeInterval: 1, repeats: false)
        // The tag names the feed, category or group, so a later sync replaces its notification.
        add(UNNotificationRequest(identifier: tag, content: content, trigger: trigger))
    }
}

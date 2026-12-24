//
//  Koin.swift
//  FeedFlow
//
//  Created by Marco Gomiero on 04/03/23.
//  Copyright © 2023 FeedFlow. All rights reserved.
//

import FeedFlowKit
import FirebaseCore
import Foundation

private class NoOpNotifier: Notifier {
    func showNewArticlesNotification(feedSourcesToNotify _: [FeedSourceToNotify]) -> Bool {
        false
    }
}

func startKoin(notifier: (any Notifier)? = nil, websiteRecovery: Bool = false) {
    // The share extension process is reused across shares, so viewDidLoad can run more than once.
    guard _feedFlowStrings == nil else { return }

    let appEnvironment: AppEnvironment
    #if DEBUG
        appEnvironment = AppEnvironment.Debug()
    #else
        appEnvironment = AppEnvironment.Release()
    #endif

    // Koin.swift is compiled into the share extension, which has no website verification.
    #if APP_EXTENSION
        let websiteSessionBridge: (any IosWebsiteSessionBridge)? = nil
        let websiteProfileCleaner: (any WebsiteProfileCleaner)? = nil
    #else
        let websiteSessionBridge: (any IosWebsiteSessionBridge)? = websiteRecovery ? WebsiteSessionBridge() : nil
        let websiteProfileCleaner: (any WebsiteProfileCleaner)? = websiteRecovery ? WebsiteProfileStore.shared : nil
    #endif

    let currentLocale = Locale.current
    let languageCode = currentLocale.language.languageCode?.identifier
    let regionCode = currentLocale.region?.identifier

    _ = doInitKoinIos(
        appEnvironment: appEnvironment,
        languageCode: languageCode,
        regionCode: regionCode,
        dropboxDataSource: DropboxDataSourceIos(),
        googleDrivePlatformClient: GoogleDrivePlatformClient(),
        appVersion: Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "",
        telemetry: TelemetryReporter(),
        notifier: notifier ?? NoOpNotifier(),
        feedUrlProtocolClasses: [FeedConditionalGetURLProtocol.self],
        // Firebase is configured after Koin starts in the app, and never in the share extension.
        isCrashReportingConfigured: { KotlinBoolean(value: FirebaseApp.app() != nil) },
        websiteSessionBridge: websiteSessionBridge,
        websiteProfileCleaner: websiteProfileCleaner
    )
    _feedFlowStrings = Deps.shared.getFeedFlowStrings()
}

// Safe: written once, on the main thread, by startKoin before anything reads it.
private nonisolated(unsafe) var _feedFlowStrings: FeedFlowStrings?
var feedFlowStrings: FeedFlowStrings {
    guard let strings = _feedFlowStrings else {
        fatalError("FeedFlowStrings not initialized. Make sure to call startKoin first.")
    }
    return strings
}

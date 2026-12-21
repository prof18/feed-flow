//
//  AppState.swift
//  FeedFlow
//
//  Created by Marco Gomiero on 29/03/23.
//  Copyright © 2023 FeedFlow. All rights reserved.
//

import Collections
import FeedFlowKit
import Foundation
import SwiftUI

@Observable
class AppState {
    private let appearance: AppAppearance
    let widgetLinks: NotificationDeepLinkStore

    @MainActor
    init(appearance: AppAppearance = AppAppearance()) {
        self.appearance = appearance
        widgetLinks = NotificationDeepLinkStore()
    }

    var snackbarQueue: Deque<SnackbarData> = Deque()
    let snackbarPresentation = SnackbarPresentation()
    var regularNavigationPath = NavigationPath()
    var colorScheme: ColorScheme? {
        get { appearance.colorScheme }
        set { appearance.colorScheme = newValue }
    }

    var redrawAfterFeedSourceEdit = false
    var pendingAddFeedUrl: String?
    var addFeedLinkRevision = 0
    var pendingBrowserURL: URL?
    var pendingExternalURL: URL?
    private(set) var menuRequest: MenuRequest?
    var shownMenuScreen: MenuAction?
    var selectedFeedSource: FeedSource?
    var articleMenu: ArticleMenuState?

    #if DEBUG
        var e2eSeedMessage: String?
    #endif

    func perform(_ action: MenuAction) {
        // Showing an open form again would lose what was typed in it.
        guard action != shownMenuScreen else { return }
        menuRequest = MenuRequest(action: action)
    }

    func navigate(route: any Hashable) {
        regularNavigationPath.append(route)
    }

    func openInAppBrowser(url: URL) {
        if url.scheme == "http" || url.scheme == "https" {
            pendingBrowserURL = url
        } else {
            pendingExternalURL = url
        }
    }

    func emitGenericError() {
        snackbarQueue.append(
            SnackbarData(
                title: feedFlowStrings.genericErrorMessage,
                subtitle: nil,
                showBanner: true
            )
        )
    }

    func updateTheme(_ themeMode: ThemeMode) {
        switch themeMode {
        case .light:
            colorScheme = .light
        case .dark:
            colorScheme = .dark
        case .oled:
            colorScheme = .dark
        case .system:
            colorScheme = nil
        }
    }
}

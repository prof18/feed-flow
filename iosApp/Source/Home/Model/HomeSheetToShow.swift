//
//  HomeSheetToShow.swift
//  FeedFlow
//
//  Created by Marco Gomiero on 30/03/23.
//  Copyright © 2023 FeedFlow. All rights reserved.
//

import FeedFlowKit
import Foundation

enum HomeSheetToShow: Identifiable, Hashable {
    case settings
    case noFeedSource
    case addFeed
    case importExport
    case editFeed(FeedSource)
    case feedSuggestions

    var id: Int {
        hashValue
    }

    /// The menu command that shows the same screen.
    var menuAction: MenuAction? {
        switch self {
        case .settings: .settings
        case .addFeed: .addFeed
        case .importExport: .importExport
        case .editFeed: .feedSettings
        case .noFeedSource, .feedSuggestions: nil
        }
    }
}

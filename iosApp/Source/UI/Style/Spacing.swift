//
//  Spacing.swift
//  FeedFlow
//
//  Created by Marco Gomiero on 29/03/23.
//  Copyright © 2023 FeedFlow. All rights reserved.
//

import Foundation
import SwiftUI

enum Spacing {
    static let xxsmall: CGFloat = 2.0
    static let xsmall: CGFloat = 4.0
    static let small: CGFloat = 8.0
    static let regular: CGFloat = 16.0
    static let medium: CGFloat = 24.0

    /// The widest iPhone in portrait, so only wider windows cap the content.
    static let emptyStateMaxWidth: CGFloat = 440.0
}

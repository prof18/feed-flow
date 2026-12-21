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
    static var xxsmall: CGFloat = 2.0
    static var xsmall: CGFloat = 4.0
    static var small: CGFloat = 8.0
    static var regular: CGFloat = 16.0
    static var medium: CGFloat = 24.0

    /// The widest iPhone in portrait, so only wider windows cap the content.
    static var emptyStateMaxWidth: CGFloat = 440.0
}

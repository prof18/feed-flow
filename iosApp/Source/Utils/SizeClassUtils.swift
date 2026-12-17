//
//  SizeClassUtils.swift
//  FeedFlow
//
//  Created by Marco Gomiero on 23/10/24.
//  Copyright © 2024 FeedFlow. All rights reserved.
//
import SwiftUI

func compactToolbarHeaderWidth(verticalSizeClass: UserInterfaceSizeClass?) -> CGFloat {
    verticalSizeClass == .compact ? 320 : 148
}

/// The system nests both buttons under its own "More options" when they don't fit next to the title.
func mergesSearchIntoMenu(hasWindowControls: Bool, windowWidth: CGFloat, headerWidth: CGFloat) -> Bool {
    // Window controls, sidebar icon, Search, more menu and the gaps between them.
    let barsWidth: CGFloat = 300
    return hasWindowControls && windowWidth < barsWidth + headerWidth
}

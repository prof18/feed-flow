package com.prof18.feedflow.desktop.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import org.jetbrains.jewel.foundation.theme.JewelTheme
import org.jetbrains.jewel.intui.standalone.styling.dark
import org.jetbrains.jewel.intui.standalone.styling.light
import org.jetbrains.jewel.ui.component.styling.SimpleListItemColors
import org.jetbrains.jewel.ui.component.styling.SimpleListItemStyle

@Composable
internal fun rememberDesktopSidebarItemStyle(): SimpleListItemStyle {
    val selectedBackground = JewelTheme.globalColors.text.normal.copy(alpha = INACTIVE_SELECTION_ALPHA)
    val isDark = JewelTheme.isDark
    return remember(isDark, selectedBackground) {
        if (isDark) {
            SimpleListItemStyle.dark(
                colors = SimpleListItemColors.dark(backgroundSelected = selectedBackground),
            ).withRoundedSelectionCorners()
        } else {
            SimpleListItemStyle.light(
                colors = SimpleListItemColors.light(backgroundSelected = selectedBackground),
            ).withRoundedSelectionCorners()
        }
    }
}

private const val INACTIVE_SELECTION_ALPHA = 0.08f

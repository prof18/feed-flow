package com.prof18.feedflow.desktop.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import com.prof18.feedflow.core.utils.getDesktopOS
import com.prof18.feedflow.core.utils.isWindows
import javax.swing.RootPaneContainer

/**
 * On Windows, FlatLaf draws the title bar with Swing. Compose turns off double buffering for its windows,
 * and Swing then paints the title bar buttons through a shared buffer that it never clears,
 * so old icons and hover colors stay visible.
 */
@Composable
internal fun WindowsTitleBarBuffering(window: RootPaneContainer) {
    if (getDesktopOS().isWindows()) {
        SideEffect(window) { window.enableTitleBarBuffering() }
    }
}

internal fun RootPaneContainer.enableTitleBarBuffering() {
    rootPane.isDoubleBuffered = true
}

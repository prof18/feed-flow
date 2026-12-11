package com.prof18.feedflow.desktop.ui.components

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import java.awt.KeyboardFocusManager
import java.awt.event.WindowEvent

internal fun isWindowCloseShortcut(
    key: Key,
    type: KeyEventType,
    isMetaPressed: Boolean,
    isCtrlPressed: Boolean,
    isShiftPressed: Boolean,
    isAltPressed: Boolean,
    isMacOs: Boolean,
): Boolean {
    if (type != KeyEventType.KeyDown || key != Key.W) return false
    if (isShiftPressed || isAltPressed) return false
    return if (isMacOs) {
        isMetaPressed && !isCtrlPressed
    } else {
        isCtrlPressed && !isMetaPressed
    }
}

// Only macOS closes the main window with the shortcut; elsewhere closing it quits the app.
internal fun isMainWindowCloseShortcut(
    key: Key,
    type: KeyEventType,
    isMetaPressed: Boolean,
    isCtrlPressed: Boolean,
    isShiftPressed: Boolean,
    isAltPressed: Boolean,
    isMacOs: Boolean,
): Boolean = isMacOs &&
    isWindowCloseShortcut(key, type, isMetaPressed, isCtrlPressed, isShiftPressed, isAltPressed, isMacOs)

// Sends the same request as the window's close button, so each window keeps its own close rules.
internal fun closeActiveWindow() {
    val focusManager = KeyboardFocusManager.getCurrentKeyboardFocusManager()
    val active = focusManager.activeWindow ?: return
    active.dispatchEvent(WindowEvent(active, WindowEvent.WINDOW_CLOSING))
}

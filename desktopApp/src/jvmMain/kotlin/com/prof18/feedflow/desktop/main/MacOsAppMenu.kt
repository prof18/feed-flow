package com.prof18.feedflow.desktop.main

import java.awt.Desktop
import java.awt.desktop.AppReopenedListener

/**
 * Routes the native macOS application menu ("Settings…" with ⌘, and "About") to the Settings window.
 * Without a preferences handler macOS hides the Settings item from the application menu.
 */
internal fun installMacOsAppMenuHandlers(onSettings: () -> Unit, onAbout: () -> Unit) {
    val desktop = desktopOrNull() ?: return
    if (desktop.isSupported(Desktop.Action.APP_PREFERENCES)) {
        desktop.setPreferencesHandler { onSettings() }
    }
    if (desktop.isSupported(Desktop.Action.APP_ABOUT)) {
        desktop.setAboutHandler { onAbout() }
    }
}

internal fun uninstallMacOsAppMenuHandlers() {
    val desktop = desktopOrNull() ?: return
    if (desktop.isSupported(Desktop.Action.APP_PREFERENCES)) desktop.setPreferencesHandler(null)
    if (desktop.isSupported(Desktop.Action.APP_ABOUT)) desktop.setAboutHandler(null)
}

/**
 * Quit (⌘Q, Dock Quit, logout) runs [onQuit] instead of exiting the JVM right away, because closing the main
 * window only hides it on macOS. The handler never answers the quit response: the app exits the process when
 * its close sequence ends, and cancelling would make macOS report that FeedFlow cancelled logout.
 */
internal fun installMacOsQuitHandler(onQuit: () -> Unit) {
    val desktop = desktopOrNull() ?: return
    if (desktop.isSupported(Desktop.Action.APP_QUIT_HANDLER)) {
        desktop.setQuitHandler { _, _ -> onQuit() }
    }
}

internal fun uninstallMacOsQuitHandler() {
    val desktop = desktopOrNull() ?: return
    if (desktop.isSupported(Desktop.Action.APP_QUIT_HANDLER)) desktop.setQuitHandler(null)
}

/** A Dock icon click while the main window is hidden brings it back. */
internal fun installMacOsReopenHandler(onReopen: () -> Unit) {
    val desktop = desktopOrNull() ?: return
    if (desktop.isSupported(Desktop.Action.APP_EVENT_REOPENED)) {
        desktop.addAppEventListener(AppReopenedListener { onReopen() })
    }
}

private fun desktopOrNull(): Desktop? = if (Desktop.isDesktopSupported()) Desktop.getDesktop() else null

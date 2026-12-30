package com.prof18.feedflow.desktop.utils

import com.prof18.feedflow.core.utils.getDesktopOS
import com.prof18.feedflow.core.utils.isLinux
import java.io.File
import kotlin.jvm.optionals.getOrNull

/**
 * On Linux, the system theme is followed with `gsettings monitor` (jSystemThemeDetector) and `gdbus monitor`.
 * Both can outlive the app, and a Flatpak keeps running until its last process ends.
 */
internal fun stopThemeMonitorOnExit() {
    if (!getDesktopOS().isLinux()) return
    Runtime.getRuntime().addShutdownHook(
        Thread {
            stopChildProcesses(command = "gsettings")
            stopChildProcesses(command = "gdbus")
        },
    )
}

internal fun stopChildProcesses(command: String) {
    ProcessHandle.current().children()
        .filter { child -> child.info().command().getOrNull()?.let { File(it).name } == command }
        .forEach { it.destroy() }
}

package com.prof18.feedflow.desktop.utils

import com.prof18.feedflow.core.utils.getDesktopOS
import com.prof18.feedflow.core.utils.isLinux
import java.io.File
import kotlin.jvm.optionals.getOrNull

/**
 * On Linux, jSystemThemeDetector follows the system theme with a `gsettings monitor` process that it never stops.
 * It outlives the app, and a Flatpak keeps running until its last process ends.
 */
internal fun stopThemeMonitorOnExit() {
    if (!getDesktopOS().isLinux()) return
    Runtime.getRuntime().addShutdownHook(Thread { stopChildProcesses(command = "gsettings") })
}

internal fun stopChildProcesses(command: String) {
    ProcessHandle.current().children()
        .filter { child -> child.info().command().getOrNull()?.let { File(it).name } == command }
        .forEach { it.destroy() }
}

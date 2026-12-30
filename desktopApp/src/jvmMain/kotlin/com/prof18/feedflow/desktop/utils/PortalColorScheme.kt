package com.prof18.feedflow.desktop.utils

import co.touchlab.kermit.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn

private const val PORTAL_NAME = "org.freedesktop.portal.Desktop"
private const val PORTAL_PATH = "/org/freedesktop/portal/desktop"
private val colorSchemePattern = Regex("""uint32 (\d+)""")

/** The latest answer from the portal. It's shared so that every window uses the
same `gdbus monitor` process. */
internal val portalDarkMode: StateFlow<Boolean?> by lazy {
    watchPortalDarkMode()
        .catch { Logger.d("Can't read the color scheme from the desktop portal", it) }
        .stateIn(CoroutineScope(Dispatchers.IO), SharingStarted.Eagerly, initialValue = null)
}

/**
 * Returns null when the portal has no preference or gives no usable answer
 *
 * org.freedesktop.appearance color-scheme indicates the system’s preferred color
 * scheme. Supported values are:
 * 0: No preference
 * 1: Prefer dark appearance
 * 2: Prefer light appearance
 */
internal fun parsePortalDarkMode(reply: String): Boolean? =
    when (colorSchemePattern.find(reply)?.groupValues?.get(1)) {
        "1" -> true
        "2" -> false
        else -> null
    }

internal fun isColorSchemeChange(line: String): Boolean =
    "Settings.SettingChanged" in line && "'color-scheme'" in line

private fun watchPortalDarkMode(): Flow<Boolean?> = flow {
    val monitor = startGdbus("monitor")
    emit(readPortalDarkMode())
    monitor.inputStream.bufferedReader().useLines { lines ->
        lines.filter(::isColorSchemeChange).forEach { _ -> emit(readPortalDarkMode()) }
    }
}

private fun readPortalDarkMode(): Boolean? {
    val process = startGdbus(
        "call",
        // ReadOne replaces Read, but older portals don't have it.
        "--method",
        "org.freedesktop.portal.Settings.Read",
        "org.freedesktop.appearance",
        "color-scheme",
    )
    return parsePortalDarkMode(process.inputStream.bufferedReader().use { it.readText() })
}

private fun startGdbus(command: String, vararg arguments: String): Process =
    ProcessBuilder("gdbus", command, "--session", "--dest", PORTAL_NAME, "--object-path", PORTAL_PATH, *arguments)
        .redirectError(ProcessBuilder.Redirect.DISCARD)
        .start()

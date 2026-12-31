package com.prof18.feedflow.desktop.utils

import co.touchlab.kermit.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.io.InputStream

private const val PORTAL_NAME = "org.freedesktop.portal.Desktop"
private const val PORTAL_PATH = "/org/freedesktop/portal/desktop"
private val colorSchemePattern = Regex("""uint32 (\d+)""")
private val readColorSchemeArguments = listOf(
    // ReadOne replaces Read, but older portals don't have it.
    "--method",
    "org.freedesktop.portal.Settings.Read",
    "org.freedesktop.appearance",
    "color-scheme",
)

/** The latest answer from the portal, shared so that every window uses the same `gdbus monitor` process. */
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

/**
 * `gdbus monitor` also reports when the portal gets an owner: once at the start if it is running, and again when it
 * starts late or restarts. Reading then covers the initial value and a portal that isn't ready when the app opens.
 */
private fun shouldReadColorScheme(line: String): Boolean =
    "$PORTAL_NAME is owned by" in line || ("Settings.SettingChanged" in line && "'color-scheme'" in line)

internal fun watchPortalDarkMode(
    runGdbus: (command: String, arguments: List<String>) -> InputStream = ::startGdbus,
): Flow<Boolean?> = flow {
    runGdbus("monitor", emptyList()).bufferedReader().useLines { lines ->
        lines.filter(::shouldReadColorScheme).forEach { _ ->
            val reply = runGdbus("call", readColorSchemeArguments).bufferedReader().use { it.readText() }
            // A failed read prints nothing: keep the last answer.
            if (reply.isNotBlank()) emit(parsePortalDarkMode(reply))
        }
    }
}.flowOn(Dispatchers.IO)

private fun startGdbus(command: String, arguments: List<String>): InputStream {
    val portal = listOf("--session", "--dest", PORTAL_NAME, "--object-path", PORTAL_PATH)
    return ProcessBuilder(listOf("gdbus", command) + portal + arguments)
        .redirectError(ProcessBuilder.Redirect.DISCARD)
        .start()
        .inputStream
}

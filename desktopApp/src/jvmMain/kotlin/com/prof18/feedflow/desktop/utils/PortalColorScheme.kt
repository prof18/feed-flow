package com.prof18.feedflow.desktop.utils

private val colorSchemePattern = Regex("""uint32 (\d+)""")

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

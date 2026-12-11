package com.prof18.feedflow.desktop.settings

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.staticCompositionLocalOf

internal const val BACK_DEPTH_SECTION = 1
internal const val BACK_DEPTH_DETAIL = 2

/** Collects the back links on screen in Settings, so Escape can go back one level from anywhere. */
internal class SettingsBackDispatcher {
    private val entries = mutableStateListOf<Entry>()

    fun canGoBack(): Boolean = entries.isNotEmpty()

    fun goBack(): Boolean {
        val entry = entries.maxByOrNull { it.depth } ?: return false
        entry.onBack()
        return true
    }

    fun register(entry: Entry) {
        entries += entry
    }

    fun unregister(entry: Entry) {
        entries -= entry
    }

    class Entry(val depth: Int, val onBack: () -> Unit)
}

@Suppress("CompositionLocalAllowlist")
internal val LocalSettingsBackDispatcher = staticCompositionLocalOf<SettingsBackDispatcher?> { null }

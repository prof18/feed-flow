package com.prof18.feedflow.desktop.settings

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import com.prof18.feedflow.desktop.settings.search.clearSettingsSearch

internal enum class SettingsEscapeAction { ClearSearch, Back, Close, Ignore }

/**
 * Escape in Settings never throws typed work away. Like native macOS settings windows,
 * it never closes Settings on macOS.
 */
internal fun settingsEscapeAction(
    hasSearchQuery: Boolean,
    canGoBack: Boolean,
    isMacOs: Boolean,
    hasUnsavedInput: Boolean,
): SettingsEscapeAction = when {
    hasSearchQuery -> SettingsEscapeAction.ClearSearch
    canGoBack -> SettingsEscapeAction.Back
    isMacOs || hasUnsavedInput -> SettingsEscapeAction.Ignore
    else -> SettingsEscapeAction.Close
}

internal fun settingsEscapeKeyHandler(
    searchState: TextFieldState,
    backDispatcher: SettingsBackDispatcher,
    isMacOs: Boolean,
    hasUnsavedInput: () -> Boolean,
    onClose: () -> Unit,
): (KeyEvent) -> Boolean = handler@{ event ->
    val isEscapeDown = event.type == KeyEventType.KeyDown && event.key == Key.Escape
    if (!isEscapeDown) return@handler false
    val action = settingsEscapeAction(
        hasSearchQuery = searchState.text.isNotEmpty(),
        canGoBack = backDispatcher.canGoBack(),
        isMacOs = isMacOs,
        hasUnsavedInput = hasUnsavedInput(),
    )
    when (action) {
        SettingsEscapeAction.ClearSearch -> searchState.clearSettingsSearch()
        SettingsEscapeAction.Back -> backDispatcher.goBack()
        SettingsEscapeAction.Close -> onClose()
        SettingsEscapeAction.Ignore -> Unit
    }
    true
}

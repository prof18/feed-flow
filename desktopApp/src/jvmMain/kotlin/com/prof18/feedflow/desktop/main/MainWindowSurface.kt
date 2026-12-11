package com.prof18.feedflow.desktop.main

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onKeyEvent
import com.prof18.feedflow.desktop.ui.LocalSurfaceKeyFallback
import com.prof18.feedflow.desktop.ui.SurfaceKeyFallback
import com.prof18.feedflow.desktop.ui.components.desktopSearchShortcuts
import org.jetbrains.jewel.foundation.theme.JewelTheme

@Composable
internal fun MainWindowSurface(
    modifier: Modifier = Modifier,
    onSearch: (() -> Unit)? = null,
    requestInitialFocus: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    var hasFocus by remember { mutableStateOf(false) }
    var isFocused by remember { mutableStateOf(false) }
    val keyFallback = remember { SurfaceKeyFallback() }
    var focusDeferred by remember { mutableStateOf(false) }
    val shortcutModifier = if (onSearch != null) {
        Modifier.desktopSearchShortcuts(onSearch)
            .onKeyEvent { isFocused && keyFallback.handle(it) }
            .focusRequester(focusRequester)
            .focusable()
    } else {
        Modifier
    }
    // While a list row takes focus back from the reader, the surface waits and then focuses itself only if no row did.
    LaunchedEffect(onSearch != null, requestInitialFocus) {
        if (onSearch == null) return@LaunchedEffect
        if (!requestInitialFocus) {
            focusDeferred = true
            return@LaunchedEffect
        }
        withFrameNanos { }
        if (!focusDeferred || !hasFocus) focusRequester.requestFocus()
        focusDeferred = false
    }
    Box(
        modifier = modifier
            .onFocusChanged {
                hasFocus = it.hasFocus
                isFocused = it.isFocused
            }
            .then(shortcutModifier)
            .background(JewelTheme.globalColors.panelBackground),
    ) {
        CompositionLocalProvider(LocalSurfaceKeyFallback provides keyFallback) { content() }
    }
}

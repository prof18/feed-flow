package com.prof18.feedflow.desktop.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type

// Focus rests on the window surface after launch, and when no article row can take it back from the reader. Keys
// pressed then reach only the surface, which hands them to the article list on screen so they work without a click.
internal class SurfaceKeyFallback {
    private var handler: ((Key) -> Boolean)? = null

    fun handle(event: KeyEvent): Boolean = event.type == KeyEventType.KeyDown &&
        !event.isCtrlPressed && !event.isAltPressed && !event.isMetaPressed &&
        keyPressed(event.key)

    fun keyPressed(key: Key): Boolean = handler?.invoke(key) == true

    fun register(handler: (Key) -> Boolean): () -> Unit {
        this.handler = handler
        return { if (this.handler === handler) this.handler = null }
    }
}

internal val LocalSurfaceKeyFallback = staticCompositionLocalOf<SurfaceKeyFallback?> { null }

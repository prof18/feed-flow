package com.prof18.feedflow.desktop.window

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** On macOS a close request hides the main window and the app keeps running in the Dock. */
internal class MainWindowVisibility(private val hidesOnClose: Boolean) {
    var isHidden by mutableStateOf(false)
        private set
    var isShowing by mutableStateOf(false)
        private set
    private var isQuitting by mutableStateOf(false)

    // A quit from the hidden state shows the window for the sync screen; the secondary windows stay closed.
    val showsSecondaryWindows: Boolean get() = isShowing && !isQuitting

    fun onCloseRequest(): CloseAction {
        if (!hidesOnClose || isQuitting) return CloseAction.Quit
        isHidden = true
        return CloseAction.Hide
    }

    fun onQuitStarted() {
        isQuitting = true
        isHidden = false
    }

    fun show() {
        isHidden = false
    }

    fun onShown() {
        isShowing = true
    }

    fun onHidden() {
        isShowing = false
    }

    enum class CloseAction { Hide, Quit }
}

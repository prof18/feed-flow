package com.prof18.feedflow.desktop.ui.components

import androidx.compose.runtime.Composable
import com.prof18.feedflow.core.utils.DesktopOS
import com.prof18.feedflow.core.utils.getDesktopOS
import com.prof18.feedflow.core.utils.isWindows

/** Emits a dialog's Cancel and primary buttons in the order the OS expects: primary first on Windows. */
// Each slot runs in one branch per OS, and the OS never changes while the app runs, so no slot state is lost.
@Suppress("ContentSlotReused")
@Composable
internal fun DialogActionButtons(
    cancel: (@Composable () -> Unit)?,
    primary: @Composable () -> Unit,
    os: DesktopOS = getDesktopOS(),
) {
    if (os.isWindows()) {
        primary()
        cancel?.invoke()
    } else {
        cancel?.invoke()
        primary()
    }
}

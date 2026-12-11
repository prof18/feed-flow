package com.prof18.feedflow.desktop.home.menubar

import androidx.compose.runtime.Composable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyShortcut
import androidx.compose.ui.window.MenuBarScope
import androidx.compose.ui.window.MenuScope
import com.prof18.feedflow.core.utils.DesktopOS
import com.prof18.feedflow.core.utils.isLinux
import com.prof18.feedflow.core.utils.isMacOs
import com.prof18.feedflow.desktop.ui.LocalFeedFlowStrings
import com.prof18.feedflow.desktop.ui.components.closeActiveWindow

@Composable
internal fun MenuBarScope.FileMenu(
    os: DesktopOS,
    state: MenuBarState,
    actions: MenuBarActions,
) {
    val strings = LocalFeedFlowStrings.current
    val isMacOS = os.isMacOs()
    Menu(strings.fileMenu, mnemonic = 'F') {
        Item(
            text = strings.refreshFeeds,
            onClick = { actions.onRefreshClick() },
            enabled = state.commands.refreshEnabled,
            shortcut = if (isMacOS) {
                KeyShortcut(Key.R, meta = true)
            } else {
                KeyShortcut(Key.F5)
            },
        )

        Item(
            text = strings.triggerFeedSync,
            onClick = { actions.onBackupClick() },
            enabled = state.isSyncUploadRequired,
        )

        Separator()

        Item(
            text = strings.importExportLabel,
            onClick = actions.onImportExportClick,
        )

        // No shortcut here: each window handles Cmd+W itself, so one press never reaches two handlers.
        if (isMacOS) {
            Separator()

            Item(
                text = strings.menuClose,
                onClick = ::closeActiveWindow,
            )
        }

        // On macOS Settings lives in the application menu (see installMacOsAppMenuHandlers).
        if (!isMacOS) {
            Item(
                text = strings.settingsTitle,
                onClick = actions.onSettingsClick,
                shortcut = KeyShortcut(Key.Comma, ctrl = true),
            )

            Separator()

            Item(
                text = if (os.isLinux()) strings.menuQuit else strings.exitMenu,
                onClick = actions.onExitClick,
                // Windows closes with Alt+F4; Ctrl+Q is the Linux convention.
                shortcut = if (os.isLinux()) KeyShortcut(Key.Q, ctrl = true) else null,
            )
        }

        DebugMenu(
            showDebugMenu = state.showDebugMenu,
            deleteFeeds = actions.deleteFeeds,
        )
    }
}

@Composable
private fun MenuScope.DebugMenu(
    showDebugMenu: Boolean,
    deleteFeeds: () -> Unit,
) {
    if (showDebugMenu) {
        Separator()

        Item(
            text = "Delete all feeds",
            onClick = {
                deleteFeeds()
            },
        )
    }
}

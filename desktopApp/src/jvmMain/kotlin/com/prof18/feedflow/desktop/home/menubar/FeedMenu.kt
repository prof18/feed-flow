package com.prof18.feedflow.desktop.home.menubar

import androidx.compose.runtime.Composable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyShortcut
import androidx.compose.ui.window.MenuBarScope
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.utils.DesktopOS
import com.prof18.feedflow.core.utils.isMacOs
import com.prof18.feedflow.desktop.ui.LocalFeedFlowStrings

@Composable
internal fun MenuBarScope.FeedMenu(
    os: DesktopOS,
    state: MenuBarState,
    callbacks: FeedMenuCallbacks,
) {
    val strings = LocalFeedFlowStrings.current
    val isMacOS = os.isMacOs()
    Menu(strings.settingsTitleFeed, mnemonic = 'E') {
        Item(
            text = strings.addFeed,
            onClick = callbacks.onAddFeed,
            shortcut = if (isMacOS) {
                KeyShortcut(Key.N, meta = true)
            } else {
                KeyShortcut(Key.N, ctrl = true)
            },
        )
        Item(
            text = strings.feedSuggestionsTitle,
            onClick = callbacks.onFeedSuggestionsClick,
        )
        Separator()
        Item(
            text = strings.markAllReadButton,
            onClick = callbacks.onMarkAllReadClick,
            enabled = state.commands.bulkActionsEnabled,
            shortcut = shortcut(isMacOS, Key.A, shift = true),
        )

        if (state.feedFilter is FeedFilter.Source) {
            Separator()
            Item(
                text = strings.openFeedSettings,
                onClick = { callbacks.onEditFeed(state.feedFilter.feedSource) },
                shortcut = if (isMacOS) {
                    KeyShortcut(Key.E, meta = true)
                } else {
                    KeyShortcut(Key.E, ctrl = true)
                },
            )
        }
    }
}

internal data class FeedMenuCallbacks(
    val onAddFeed: () -> Unit,
    val onEditFeed: (FeedSource) -> Unit,
    val onFeedSuggestionsClick: () -> Unit,
    val onMarkAllReadClick: () -> Unit,
)

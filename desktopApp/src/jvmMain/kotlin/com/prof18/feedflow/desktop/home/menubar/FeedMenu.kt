package com.prof18.feedflow.desktop.home.menubar

import androidx.compose.runtime.Composable
import androidx.compose.ui.window.MenuBarScope
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.utils.DesktopOS
import com.prof18.feedflow.desktop.shortcuts.DesktopMenuShortcut
import com.prof18.feedflow.desktop.ui.LocalFeedFlowStrings

@Composable
internal fun MenuBarScope.FeedMenu(
    os: DesktopOS,
    state: MenuBarState,
    callbacks: FeedMenuCallbacks,
) {
    val strings = LocalFeedFlowStrings.current
    Menu(strings.settingsTitleFeed, mnemonic = 'E') {
        Item(
            text = strings.addFeed,
            onClick = callbacks.onAddFeed,
            shortcut = DesktopMenuShortcut.AddFeed.keyShortcut(os),
        )
        Item(
            text = strings.feedSuggestionsTitle,
            onClick = callbacks.onFeedSuggestionsClick,
        )
        Separator()
        Item(
            text = strings.markAllReadButton,
            onClick = callbacks.onMarkAllReadClick,
            enabled = state.commands.bulkActionsEnabled && state.feedFilter !is FeedFilter.Read,
            shortcut = DesktopMenuShortcut.MarkAllRead.keyShortcut(os),
        )

        if (state.feedFilter is FeedFilter.Source) {
            Separator()
            Item(
                text = strings.openFeedSettings,
                onClick = { callbacks.onEditFeed(state.feedFilter.feedSource) },
                shortcut = DesktopMenuShortcut.FeedSettings.keyShortcut(os),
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

package com.prof18.feedflow.desktop.home

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

internal class DesktopHomeListStateStore(
    private val createListState: () -> LazyListState = { LazyListState() },
) {
    private val listStatesByLayout = mutableMapOf<Boolean, LazyListState>()
    private var scrolledSwitchId = 0

    fun getListState(isMultiPaneLayoutEnabled: Boolean): LazyListState =
        listStatesByLayout.getOrPut(isMultiPaneLayoutEnabled, createListState)

    /**
     * Another feed opens at its first article, in both layouts and also when it was selected while Home was hidden.
     * Returns whether this was another feed.
     */
    fun scrollToTopOnFeedSwitch(switchId: Int): Boolean {
        if (scrolledSwitchId == switchId) return false
        scrolledSwitchId = switchId
        listStatesByLayout.values.forEach { it.requestScrollToItem(0) }
        return true
    }
}

@Composable
internal fun rememberDesktopHomeListStateStore(): DesktopHomeListStateStore =
    remember { DesktopHomeListStateStore() }

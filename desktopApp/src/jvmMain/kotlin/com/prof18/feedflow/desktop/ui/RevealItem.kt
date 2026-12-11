package com.prof18.feedflow.desktop.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.runtime.snapshotFlow
import com.prof18.feedflow.desktop.ui.components.centerItem
import com.prof18.feedflow.shared.presentation.model.isFullyVisibleInViewport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first

// Centres the row in the list. With centre false, a row already fully visible stays where it is, as when focus
// returns to the list. A user scroll interrupting the slide still counts as revealed.
suspend fun LazyListState.revealItem(index: Int, centre: Boolean = false, animate: Boolean = false) {
    snapshotFlow { layoutInfo.totalItemsCount > 0 }.first { it }
    val info = layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.index == index }
    val visible = item != null && isFullyVisibleInViewport(
        itemStart = item.offset,
        itemSize = item.size,
        viewportEndOffset = info.viewportEndOffset,
        afterContentPadding = info.afterContentPadding,
    )
    if (visible && !centre) return
    revealInterruptibly { centerItem(index, animate) }
}

suspend fun LazyStaggeredGridState.revealItem(index: Int, centre: Boolean = false, animate: Boolean = false) {
    snapshotFlow { layoutInfo.totalItemsCount > 0 }.first { it }
    val info = layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.index == index }
    val visible = item != null && isFullyVisibleInViewport(
        itemStart = item.offset.y,
        itemSize = item.size.height,
        viewportEndOffset = info.viewportEndOffset,
        afterContentPadding = info.afterContentPadding,
    )
    if (visible && !centre) return
    revealInterruptibly { centerItem(index, animate) }
}

@Suppress("SwallowedException")
private suspend fun revealInterruptibly(scroll: suspend () -> Unit) {
    try {
        scroll()
    } catch (e: CancellationException) {
        // A user scroll interrupts the animation; that still counts as revealed.
        // When the caller itself is cancelled (the list left composition), keep propagating.
        currentCoroutineContext().ensureActive()
    }
}

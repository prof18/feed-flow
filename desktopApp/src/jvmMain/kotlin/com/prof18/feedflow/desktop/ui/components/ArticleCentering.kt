package com.prof18.feedflow.desktop.ui.components

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.runtime.withFrameNanos
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max

internal suspend fun LazyListState.centerItem(index: Int, animate: Boolean) {
    if (animate) {
        slideToCenter { centerDistance(index) }
    } else {
        if (layoutInfo.visibleItemsInfo.none { it.index == index }) scrollToItem(index)
        scrollBy(centerDistance(index))
    }
}

internal suspend fun LazyStaggeredGridState.centerItem(index: Int, animate: Boolean) {
    // The grid's first visible index is the lowest across lanes, so it can't tell which way an off-screen card lies:
    // the grid's own scroll to the card finds it first.
    if (layoutInfo.visibleItemsInfo.none { it.index == index }) {
        if (animate) animateScrollToItem(index) else scrollToItem(index)
    }
    if (animate) slideToCenter { centerDistance(index) } else scrollBy(centerDistance(index))
}

// Closes a share of the remaining distance each frame, so rows of any height land exactly in the middle and a
// held key keeps one continuous slide instead of restarting an animation on every repeat.
private suspend fun ScrollableState.slideToCenter(distance: () -> Float) {
    scroll {
        var lastFrame = withFrameNanos { it }
        while (abs(distance()) >= 1f) {
            val frame = withFrameNanos { it }
            val remaining = distance()
            val share = 1f - exp(-(frame - lastFrame) / SlideTimeConstantNanos)
            lastFrame = frame
            val step = if (abs(remaining * share) < 1f) remaining.coerceIn(-1f, 1f) else remaining * share
            // Nothing moved: the list is at its start or end.
            if (scrollBy(step) == 0f) break
        }
    }
}

private fun LazyListState.centerDistance(index: Int): Float {
    val info = layoutInfo
    val space = info.viewportEndOffset - info.afterContentPadding
    val item = info.visibleItemsInfo.firstOrNull { it.index == index }
        ?: return if (index < firstVisibleItemIndex) -space.toFloat() else space.toFloat()
    return centerDistance(item.offset, item.size, space)
}

private fun LazyStaggeredGridState.centerDistance(index: Int): Float {
    val info = layoutInfo
    val space = info.viewportEndOffset - info.afterContentPadding
    val item = info.visibleItemsInfo.firstOrNull { it.index == index }
        ?: return if (index < firstVisibleItemIndex) -space.toFloat() else space.toFloat()
    return centerDistance(item.offset.y, item.size.height, space)
}

// An item taller than the list starts at the top instead, so its title stays visible.
private fun centerDistance(offset: Int, size: Int, space: Int): Float =
    (offset - max(0, (space - size) / 2)).toFloat()

private const val SlideTimeConstantNanos = 70_000_000f

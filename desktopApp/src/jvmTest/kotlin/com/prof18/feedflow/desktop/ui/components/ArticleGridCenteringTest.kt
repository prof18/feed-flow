package com.prof18.feedflow.desktop.ui.components

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Rule
import org.junit.Test

class ArticleGridCenteringTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `a card above the viewport is reached while a taller card in the other lane is still visible`() {
        lateinit var state: LazyStaggeredGridState
        lateinit var scope: CoroutineScope
        rule.setContent {
            state = rememberLazyStaggeredGridState()
            scope = rememberCoroutineScope()
            Box(Modifier.size(width = 400.dp, height = 300.dp)) {
                LazyVerticalStaggeredGrid(columns = StaggeredGridCells.Fixed(2), state = state) {
                    // Card 0 fills one lane for a long way; every later, short card goes to the other lane.
                    items(ITEM_COUNT) { index ->
                        Box(Modifier.fillMaxWidth().height(if (index == 0) TALL_CARD.dp else SHORT_CARD.dp))
                    }
                }
            }
        }
        rule.runOnIdle { scope.launch { state.scrollBy(SCROLLED_PX) } }
        rule.runOnIdle {
            // The target card is above the viewport, but card 0 keeps the grid's first visible index at 0.
            check(state.layoutInfo.visibleItemsInfo.none { it.index == TARGET })
            check(state.firstVisibleItemIndex == 0)
            scope.launch { state.centerItem(TARGET, animate = true) }
        }
        rule.waitUntil(timeoutMillis = 5_000) {
            state.layoutInfo.visibleItemsInfo.any { it.index == TARGET } && !state.isScrollInProgress
        }
    }

    private companion object {
        const val ITEM_COUNT = 40
        const val TALL_CARD = 3_000
        const val SHORT_CARD = 100
        const val TARGET = 5
        const val SCROLLED_PX = 1_500f
    }
}

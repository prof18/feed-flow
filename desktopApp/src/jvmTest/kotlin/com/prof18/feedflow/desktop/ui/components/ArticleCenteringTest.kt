package com.prof18.feedflow.desktop.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedFontSizes
import com.prof18.feedflow.core.model.FeedLayout
import com.prof18.feedflow.core.model.SwipeActionType
import com.prof18.feedflow.core.model.SwipeActions
import com.prof18.feedflow.desktop.ui.LocalFeedFlowStrings
import com.prof18.feedflow.desktop.ui.LocalReduceMotion
import com.prof18.feedflow.i18n.EnFeedFlowStrings
import com.prof18.feedflow.shared.presentation.model.NextFeedDisplayState
import kotlinx.collections.immutable.toImmutableList
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(Parameterized::class)
class ArticleCenteringTest(private val layout: FeedLayout) {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `arrows keep the focused article centred between the ends of the list`() {
        setList()
        val topBefore = top(0)
        row(0).requestFocus()
        press(0, Key.DirectionDown)
        assertEquals(topBefore, top(0), "the list moved before the focus reached the middle")

        for (index in 1 until MIDDLE) press(index, Key.DirectionDown)
        assertCentred(MIDDLE)
        press(MIDDLE, Key.DirectionDown)
        assertCentred(MIDDLE + 1)
        press(MIDDLE + 1, Key.DirectionUp)
        assertCentred(MIDDLE)
    }

    @Test
    fun `page keys centre the article they land on`() {
        setList()
        row(0).requestFocus()
        for (index in 0 until MIDDLE) press(index, Key.DirectionDown)
        press(MIDDLE, Key.PageDown)
        val landed = (MIDDLE + 1 until ARTICLE_COUNT).first { focused(it) }
        assertTrue(landed > MIDDLE + 1)
        assertCentred(landed)
        press(landed, Key.PageUp)
        assertCentred((0 until ARTICLE_COUNT).first { focused(it) })
    }

    @Test
    fun `a held page key keeps the focus in the list`() {
        setList()
        row(0).requestFocus()
        row(0).performKeyInput { repeat(HELD_PRESSES) { pressKey(Key.PageDown) } }
        rule.waitForIdle()
        assertCentred((1 until ARTICLE_COUNT).first { focused(it) })
    }

    @Test
    fun `end and home land on the last and first article`() {
        setList()
        row(0).requestFocus()
        press(0, Key.MoveEnd)
        row(ARTICLE_COUNT - 1).assertIsDisplayed().assertIsFocused()
        press(ARTICLE_COUNT - 1, Key.MoveHome)
        row(0).assertIsDisplayed().assertIsFocused()
    }

    @Test
    fun `the list slides instead of jumping`() {
        setList()
        row(0).requestFocus()
        for (index in 0 until MIDDLE) press(index, Key.DirectionDown)
        val start = top(MIDDLE)

        rule.mainClock.autoAdvance = false
        row(MIDDLE).performKeyInput { pressKey(Key.DirectionDown) }
        repeat(SLIDE_FRAMES) { rule.mainClock.advanceTimeByFrame() }
        val sliding = top(MIDDLE)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        val end = top(MIDDLE)

        if (layout == FeedLayout.LIST) assertTrue(sliding < start && sliding > end, "$start, $sliding, $end")
    }

    @Test
    fun `reduced motion centres without sliding`() {
        setList(reduceMotion = true)
        row(0).requestFocus()
        for (index in 0 until MIDDLE) press(index, Key.DirectionDown)

        rule.mainClock.autoAdvance = false
        row(MIDDLE).performKeyInput { pressKey(Key.DirectionDown) }
        repeat(SLIDE_FRAMES) { rule.mainClock.advanceTimeByFrame() }
        assertCentred(MIDDLE + 1)
    }

    @Test
    fun `clicking a visible article keeps the list in place`() {
        setList()
        val before = top(1)
        row(1).performClick()
        rule.waitForIdle()
        assertEquals(before, top(1))
    }

    private fun row(index: Int) = rule.onNodeWithTag("article_row_${revealId(index).replace('-', '_')}")

    private fun top(index: Int) = row(index).fetchSemanticsNode().boundsInRoot.top

    private fun focused(index: Int) = runCatching { row(index).assertIsFocused() }.isSuccess

    private fun press(index: Int, key: Key) {
        row(index).performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    private fun assertCentred(index: Int) {
        row(index).assertIsFocused()
        val node = row(index).fetchSemanticsNode()
        val center = node.positionInRoot.y + node.size.height / 2f
        val expected = rule.onNodeWithTag(LIST_BOX).fetchSemanticsNode().size.height / 2f
        assertTrue(abs(center - expected) <= TOLERANCE_PX, "row $index centre $center, expected $expected")
    }

    private fun setList(reduceMotion: Boolean = false) {
        rule.setContent {
            CompositionLocalProvider(
                LocalFeedFlowStrings provides EnFeedFlowStrings,
                LocalReduceMotion provides reduceMotion,
            ) {
                FeedFlowTheme(darkTheme = false, useOledTheme = false) {
                    Box(Modifier.testTag(LIST_BOX).size(width = 1_000.dp, height = 700.dp)) {
                        DesktopArticleList(
                            feedItems = createRevealItems(ARTICLE_COUNT).toImmutableList(),
                            nextFeedState = NextFeedDisplayState.NextFeedDisplayDisabledState,
                            feedFontSize = FeedFontSizes(),
                            feedLayout = layout,
                            currentFeedFilter = FeedFilter.Timeline,
                            shareMenuLabel = EnFeedFlowStrings.menuCopyLink,
                            shareCommentsMenuLabel = EnFeedFlowStrings.menuCopyLinkComments,
                            swipeActions = SwipeActions(SwipeActionType.NONE, SwipeActionType.NONE),
                            onVisibleFeedItemsChanged = {},
                            requestMoreItems = {},
                            onFeedItemClick = {},
                            onOpenInBrowser = {},
                            onBookmarkClick = { _, _ -> },
                            onReadStatusClick = { _, _ -> },
                            onCommentClick = {},
                            markAllAsRead = {},
                            onShareClick = {},
                            onOpenFeedSettings = {},
                            onOpenFeedWebsite = {},
                            onNavigateNext = {},
                            showFooter = false,
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    companion object {
        private const val ARTICLE_COUNT = 60
        private const val MIDDLE = 24
        private const val SLIDE_FRAMES = 4
        private const val HELD_PRESSES = 2
        private const val TOLERANCE_PX = 1.5f
        private const val LIST_BOX = "list_box"

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun layouts(): List<Array<FeedLayout>> = listOf(FeedLayout.LIST, FeedLayout.GRID).map { arrayOf(it) }
    }
}

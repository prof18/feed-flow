package com.prof18.feedflow.desktop.ui.components

import androidx.compose.ui.input.key.Key
import com.prof18.feedflow.core.model.VisibleFeedItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ArticleViewportTest {
    @Test
    fun `moving from a removed article's gap reaches the rows on both sides of it`() {
        val ids = listOf("a", "c", "d")
        // "b" sat at index 1 before it left the list.
        assertEquals("c", moveFromArticleGap(ids, gapIndex = 1, delta = 1))
        assertEquals("d", moveFromArticleGap(ids, gapIndex = 1, delta = 2))
        assertEquals("a", moveFromArticleGap(ids, gapIndex = 1, delta = -1))
        assertEquals("d", moveFromArticleGap(ids, gapIndex = 1, delta = ids.size))
        // The removed article was the last one: nothing lies below it.
        assertNull(moveFromArticleGap(ids, gapIndex = 3, delta = 1))
        assertEquals("d", moveFromArticleGap(ids, gapIndex = 3, delta = -1))
        // The removed article was the first one: nothing lies above it.
        assertNull(moveFromArticleGap(ids, gapIndex = 0, delta = -1))
        assertNull(moveFromArticleGap(ids, gapIndex = 0, delta = -ids.size))
        assertEquals("a", moveFromArticleGap(ids, gapIndex = 0, delta = 1))
    }

    @Test
    fun `footer cannot be mistaken for an article with the same id`() {
        val ids = listOf("footer", "second")
        assertEquals(
            listOf(VisibleFeedItem("footer", 0)),
            visibleArticles(ids, listOf(ArticleKey("footer"), ArticleFooterKey)),
        )
    }

    @Test
    fun `visibility follows ids after read items leave the timeline`() {
        assertEquals(
            listOf(VisibleFeedItem("third", 1), VisibleFeedItem("second", 0)),
            visibleArticles(
                listOf("second", "third"),
                listOf(ArticleKey("third"), ArticleKey("first"), ArticleKey("second")),
            ),
        )
    }

    @Test
    fun `empty or unmeasured viewport does not request a page`() {
        assertNull(articlePageRequest(emptyList(), emptyList()))
        assertNull(articlePageRequest(listOf("one"), emptyList()))
        assertNull(articlePageRequest(listOf("one"), listOf(ArticleFooterKey)))
    }

    @Test
    fun `request near end is keyed to the loaded tail so next page can load without scrolling`() {
        val ids = (0..29).map(Int::toString)
        assertNull(articlePageRequest(ids, listOf(ArticleKey("4"))))
        assertEquals("29", articlePageRequest(ids, listOf(ArticleKey("16"))))
        assertEquals("39", articlePageRequest(ids + (30..39).map(Int::toString), listOf(ArticleKey("29"))))
    }

    @Test
    fun `arrow focus survives a prepend and repairs removal without activation`() {
        assertEquals("second", moveArticleFocus(listOf("first", "second", "third"), "first", 1))
        assertEquals("third", moveArticleFocus(listOf("first", "second", "third"), "third", 1))
        assertEquals("first", moveArticleFocus(listOf("first", "second"), "removed", 1))
        assertNull(moveArticleFocus(emptyList(), "removed", 1))
    }

    @Test
    fun `list keys move focus by a row, a page or to either end`() {
        assertEquals(1, articleFocusDelta(Key.DirectionDown, visibleArticleCount = 5, size = 30))
        assertEquals(-1, articleFocusDelta(Key.DirectionUp, visibleArticleCount = 5, size = 30))
        assertEquals(4, articleFocusDelta(Key.PageDown, visibleArticleCount = 5, size = 30))
        assertEquals(-4, articleFocusDelta(Key.PageUp, visibleArticleCount = 5, size = 30))
        assertEquals(-30, articleFocusDelta(Key.MoveHome, visibleArticleCount = 5, size = 30))
        assertEquals(30, articleFocusDelta(Key.MoveEnd, visibleArticleCount = 5, size = 30))
        assertNull(articleFocusDelta(Key.Enter, visibleArticleCount = 5, size = 30))
    }

    @Test
    fun `a page moves at least one row when one article or none is visible`() {
        assertEquals(1, articleFocusDelta(Key.PageDown, visibleArticleCount = 1, size = 30))
        assertEquals(-1, articleFocusDelta(Key.PageUp, visibleArticleCount = 0, size = 30))
    }
}

package com.prof18.feedflow.desktop.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedFontSizes
import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.model.FeedItemUrlInfo
import com.prof18.feedflow.core.model.FeedLayout
import com.prof18.feedflow.core.model.SwipeActionType
import com.prof18.feedflow.core.model.SwipeActions
import com.prof18.feedflow.desktop.ui.LocalFeedFlowStrings
import com.prof18.feedflow.desktop.ui.LocalSurfaceKeyFallback
import com.prof18.feedflow.desktop.ui.SurfaceKeyFallback
import com.prof18.feedflow.i18n.EnFeedFlowStrings
import com.prof18.feedflow.shared.presentation.model.NextFeedDisplayState
import kotlinx.collections.immutable.toImmutableList
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(Parameterized::class)
class ArticleKeyboardNavigationTest(private val layout: FeedLayout) {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `arrow navigation scrolls to articles and actions retain the intended target`() {
        val opened = mutableListOf<FeedItemUrlInfo>()
        val bookmarks = mutableListOf<Pair<FeedItemId, Boolean>>()
        val websites = mutableListOf<String>()
        val feedSettings = mutableListOf<String>()
        var gridArrangement: Boolean? = null
        val items = (0 until ITEM_COUNT).map { index ->
            ArticleRowTest.article.copy(
                id = "keyboard_$index",
                url = "https://example.com/article/$index",
                title = "Keyboard article $index",
                feedSource = ArticleRowTest.article.feedSource.copy(
                    id = "source_$index",
                    websiteUrl = "https://example.com/source/$index",
                ),
            )
        }.toImmutableList()
        rule.setContent {
            CompositionLocalProvider(LocalFeedFlowStrings provides EnFeedFlowStrings) {
                FeedFlowTheme(darkTheme = true, useOledTheme = true) {
                    Box(Modifier.size(width = 720.dp, height = 280.dp)) {
                        DesktopArticleList(
                            feedItems = items,
                            nextFeedState = NextFeedDisplayState.NextFeedDisplayDisabledState,
                            feedFontSize = FeedFontSizes(),
                            feedLayout = layout,
                            currentFeedFilter = FeedFilter.Timeline,
                            shareMenuLabel = EnFeedFlowStrings.menuCopyLink,
                            shareCommentsMenuLabel = EnFeedFlowStrings.menuCopyLinkComments,
                            swipeActions = SwipeActions(SwipeActionType.NONE, SwipeActionType.NONE),
                            onVisibleFeedItemsChanged = {},
                            requestMoreItems = {},
                            onFeedItemClick = opened::add,
                            onOpenInBrowser = {},
                            onBookmarkClick = { id, value -> bookmarks += id to value },
                            onReadStatusClick = { _, _ -> },
                            onCommentClick = {},
                            markAllAsRead = {},
                            onShareClick = {},
                            onOpenFeedSettings = { feedSettings += it.id },
                            onOpenFeedWebsite = websites::add,
                            onNavigateNext = {},
                            onGridArrangementChanged = { gridArrangement = it },
                            showFooter = false,
                        )
                    }
                }
            }
        }

        rule.runOnIdle { assertEquals(layout == FeedLayout.GRID, gridArrangement) }
        fun row(index: Int) = rule.onNodeWithTag("article_row_keyboard_$index")
        row(0).requestFocus()
        row(0).performKeyInput { pressKey(Key.DirectionUp) }
        row(0).assertIsDisplayed().assertIsFocused()
        for (index in 1 until ITEM_COUNT) {
            row(index - 1).performKeyInput { pressKey(Key.DirectionDown) }
            row(index).assertIsDisplayed().assertIsFocused()
        }
        val last = row(ITEM_COUNT - 1)
        last.performKeyInput { pressKey(Key.DirectionDown) }
        last.assertIsDisplayed().assertIsFocused()
        last.performKeyInput { pressKey(Key.Enter) }
        rule.runOnIdle { assertEquals(listOf(items.last().id), opened.map { it.id }) }

        last.performKeyInput { pressKey(Key.Menu) }
        val settings = rule.onNodeWithText(EnFeedFlowStrings.openFeedSettings)
        settings.assertIsDisplayed().performKeyInput { pressKey(Key.DirectionDown) }
        settings.assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        val website = rule.onNodeWithText(EnFeedFlowStrings.openFeedWebsiteButton)
        website.assertIsFocused().performKeyInput { pressKey(Key.Enter) }
        settings.assertDoesNotExist()
        last.assertIsFocused()
        rule.runOnIdle {
            assertEquals(listOf(items.last().feedSource.websiteUrl), websites)
            assertEquals(listOf(items.last().id), opened.map { it.id })
            assertEquals(emptyList(), feedSettings)
            assertEquals(emptyList(), bookmarks)
        }

        for (index in ITEM_COUNT - 2 downTo 0) {
            row(index + 1).performKeyInput { pressKey(Key.DirectionUp) }
            row(index).assertIsDisplayed().assertIsFocused()
        }
    }

    @Test
    fun `page home and end keys move focus through the list`() {
        setKeyboardList()
        fun row(index: Int) = rule.onNodeWithTag("article_row_keyboard_$index")
        row(0).requestFocus()
        row(0).performKeyInput { pressKey(Key.MoveEnd) }
        row(ITEM_COUNT - 1).assertIsDisplayed().assertIsFocused()
        row(ITEM_COUNT - 1).performKeyInput { pressKey(Key.MoveHome) }
        row(0).assertIsDisplayed().assertIsFocused()
        row(0).performKeyInput { pressKey(Key.PageDown) }
        rule.onNode(hasTestTag("article_row_keyboard_0") and isFocused()).assertDoesNotExist()
        rule.onNode(isFocused()).performKeyInput { pressKey(Key.MoveHome) }
        row(0).assertIsDisplayed().assertIsFocused()
    }

    @Test
    fun `a focus request focuses and reveals its article once`() {
        val lastId = "keyboard_${ITEM_COUNT - 1}"
        var focusArticleId by mutableStateOf<String?>(lastId)
        setKeyboardList(
            focusArticleId = { focusArticleId },
            onArticleFocused = { focusArticleId = null },
        )
        rule.onNodeWithTag("article_row_$lastId").assertIsDisplayed().assertIsFocused()
        rule.runOnIdle { assertNull(focusArticleId) }
    }

    @Test
    fun `a focus request for an article no longer listed focuses a row`() {
        var focusArticleId by mutableStateOf<String?>("missing")
        setKeyboardList(
            focusArticleId = { focusArticleId },
            onArticleFocused = { focusArticleId = null },
        )
        rule.onNodeWithTag("article_row_keyboard_0").assertIsDisplayed().assertIsFocused()
        rule.runOnIdle { assertNull(focusArticleId) }
    }

    @Test
    fun `the arrow keys open the article they stop on once released`() {
        val opened = mutableListOf<String>()
        setKeyboardList(onKeyboardArticleSelected = { opened += it.id })
        fun row(index: Int) = rule.onNodeWithTag("article_row_keyboard_$index")
        row(0).requestFocus()

        row(0).performKeyInput {
            keyDown(Key.DirectionDown)
            keyUp(Key.DirectionDown)
        }
        row(1).assertIsFocused()
        rule.runOnIdle { assertEquals(listOf("keyboard_1"), opened) }

        row(1).performKeyInput {
            keyDown(Key.PageDown)
            keyUp(Key.PageDown)
            keyDown(Key.MoveEnd)
        }
        // Page Down was released, End is still held: only the article Page Down stopped on has opened.
        rule.runOnIdle { assertEquals(2, opened.size) }
        rule.onNode(isFocused()).performKeyInput { keyUp(Key.MoveEnd) }
        row(ITEM_COUNT - 1).assertIsFocused()
        rule.runOnIdle { assertEquals("keyboard_${ITEM_COUNT - 1}", opened.last()) }

        // Enter opens through the row's click action, not through this callback.
        row(ITEM_COUNT - 1).performKeyInput { pressKey(Key.Enter) }
        rule.runOnIdle { assertEquals(3, opened.size) }
    }

    @Test
    fun `a list key that reaches the window surface selects the top article`() {
        val fallback = SurfaceKeyFallback()
        setKeyboardList(keyFallback = fallback)

        rule.runOnIdle { assertTrue(fallback.keyPressed(Key.DirectionDown)) }
        rule.onNodeWithTag("article_row_keyboard_0").assertIsFocused()
        rule.runOnIdle { assertFalse(fallback.keyPressed(Key.A)) }
    }

    @Test
    fun `the next key moves on from the article that left the list after opening`() {
        var hidden by mutableStateOf(emptySet<String>())
        val clicked = mutableListOf<String>()
        // Like Hide right away: opening an article marks it read, which removes it from the list.
        setKeyboardList(
            onKeyboardArticleSelected = { hidden = hidden + it.id },
            hiddenIds = { hidden },
            onFeedItemClick = { clicked += it.id },
        )
        fun row(index: Int) = rule.onNodeWithTag("article_row_keyboard_$index")
        row(0).requestFocus()

        row(0).performKeyInput { pressKey(Key.DirectionDown) }
        rule.runOnIdle { assertEquals(setOf("keyboard_1"), hidden) }
        row(2).assertIsFocused()

        // Down opens the article that took the removed one's place instead of skipping it.
        rule.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
        rule.runOnIdle { assertEquals(setOf("keyboard_1", "keyboard_2"), hidden) }
        row(3).assertIsFocused()

        // Enter moves into the article still open in the reader, not the row that took its place.
        rule.onNode(isFocused()).performKeyInput { pressKey(Key.Enter) }
        rule.runOnIdle { assertEquals(listOf("keyboard_2"), clicked) }
    }

    @Test
    fun `a key that goes nowhere from the last row's gap keeps Enter on the article left open`() {
        var hidden by mutableStateOf(emptySet<String>())
        val clicked = mutableListOf<String>()
        setKeyboardList(
            onKeyboardArticleSelected = { hidden = hidden + it.id },
            hiddenIds = { hidden },
            onFeedItemClick = { clicked += it.id },
        )
        rule.onNodeWithTag("article_row_keyboard_0").requestFocus()
        rule.onNode(isFocused()).performKeyInput { pressKey(Key.MoveEnd) }
        val last = "keyboard_${ITEM_COUNT - 1}"
        rule.waitUntil(5_000) { last in hidden }

        rule.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
        rule.onNode(isFocused()).performKeyInput { pressKey(Key.Enter) }
        rule.runOnIdle { assertEquals(listOf(last), clicked) }
    }

    private fun setKeyboardList(
        focusArticleId: () -> String? = { null },
        onArticleFocused: () -> Unit = {},
        onKeyboardArticleSelected: ((FeedItemUrlInfo) -> Unit)? = null,
        keyFallback: SurfaceKeyFallback? = null,
        hiddenIds: () -> Set<String> = { emptySet() },
        onFeedItemClick: (FeedItemUrlInfo) -> Unit = {},
    ) {
        val items = (0 until ITEM_COUNT).map { index ->
            ArticleRowTest.article.copy(
                id = "keyboard_$index",
                url = "https://example.com/article/$index",
                title = "Keyboard article $index",
            )
        }.toImmutableList()
        rule.setContent {
            CompositionLocalProvider(
                LocalFeedFlowStrings provides EnFeedFlowStrings,
                LocalSurfaceKeyFallback provides keyFallback,
            ) {
                FeedFlowTheme(darkTheme = true, useOledTheme = true) {
                    Box(Modifier.size(width = 720.dp, height = 280.dp)) {
                        DesktopArticleList(
                            feedItems = items.filterNot { it.id in hiddenIds() }.toImmutableList(),
                            nextFeedState = NextFeedDisplayState.NextFeedDisplayDisabledState,
                            feedFontSize = FeedFontSizes(),
                            feedLayout = layout,
                            currentFeedFilter = FeedFilter.Timeline,
                            shareMenuLabel = EnFeedFlowStrings.menuCopyLink,
                            shareCommentsMenuLabel = EnFeedFlowStrings.menuCopyLinkComments,
                            swipeActions = SwipeActions(SwipeActionType.NONE, SwipeActionType.NONE),
                            onVisibleFeedItemsChanged = {},
                            requestMoreItems = {},
                            onFeedItemClick = onFeedItemClick,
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
                            focusArticleId = focusArticleId(),
                            onArticleFocused = onArticleFocused,
                            onKeyboardArticleSelected = onKeyboardArticleSelected,
                        )
                    }
                }
            }
        }
    }

    companion object {
        private const val ITEM_COUNT = 12

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun layouts(): List<Array<FeedLayout>> = listOf(FeedLayout.LIST, FeedLayout.GRID).map { arrayOf(it) }
    }
}

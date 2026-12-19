@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package com.prof18.feedflow.desktop.reaadermode

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.dragAndDrop
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import coil3.request.ImageResult
import com.prof18.feedflow.core.model.ArticleOpenMode
import com.prof18.feedflow.core.model.ArticleReportUiState
import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.model.FeedItemUrlInfo
import com.prof18.feedflow.core.model.ReaderModeData
import com.prof18.feedflow.core.model.ReaderModeDefaults
import com.prof18.feedflow.core.model.ReaderModeState
import com.prof18.feedflow.core.model.ShownContentSource
import com.prof18.feedflow.core.utils.getDesktopOS
import com.prof18.feedflow.core.utils.isMacOs
import com.prof18.feedflow.desktop.testing.TestClipboard
import com.prof18.feedflow.desktop.ui.LocalFeedFlowStrings
import com.prof18.feedflow.desktop.ui.components.FeedFlowTheme
import com.prof18.feedflow.i18n.EnFeedFlowStrings
import org.junit.After
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DesktopReaderContentTest {
    @get:Rule
    val rule = createComposeRule()

    private val imageLoader = ImageLoader.Builder(PlatformContext.INSTANCE).build()

    // Fails every request at once, so the failed-image state never waits on real file I/O.
    private val failingImageLoader = ImageLoader.Builder(PlatformContext.INSTANCE)
        .components {
            add(
                object : Interceptor {
                    override suspend fun intercept(chain: Interceptor.Chain): ImageResult =
                        ErrorResult(null, chain.request, IllegalStateException("Image load disabled in tests"))
                },
            )
        }
        .build()

    @Test
    fun `loading transitions to actual Jewel content without retaining the spinner`() {
        val state = mutableStateOf<ReaderModeState>(ReaderModeState.Loading)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CompositionLocalProvider(LocalFeedFlowStrings provides EnFeedFlowStrings) {
                FeedFlowTheme(darkTheme = true, useOledTheme = false) {
                    DesktopReaderContent(
                        state = state.value,
                        fontSize = ReaderModeDefaults.FONT_SIZE,
                        lineHeight = ReaderModeDefaults.LINE_HEIGHT,
                        imageLoader = imageLoader,
                        onOpenInBrowser = {},
                        onHoveredLinkChange = {},
                        modifier = Modifier.fillMaxSize(),
                        loadingArticle = LOADING_ARTICLE,
                    )
                }
            }
        }
        // The selected article's header shows at once; the spinner waits so quick loads never flash.
        var frames = 0
        while (frames < HEADER_FRAME_BUDGET && !hasText(LOADING_ARTICLE.title!!)) {
            rule.mainClock.advanceTimeByFrame()
            Thread.sleep(10)
            frames++
        }
        assertTrue(hasText(LOADING_ARTICLE.title!!), "The loading header must show the selected article")
        rule.onNodeWithTag(READER_LOADING_TAG).assertDoesNotExist()
        rule.mainClock.advanceTimeBy(400)
        rule.onNodeWithTag(READER_LOADING_TAG).assertIsDisplayed()

        rule.mainClock.autoAdvance = true
        rule.runOnIdle { state.value = success() }
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithText(BODY_TEXT).fetchSemanticsNodes().isNotEmpty()
        }

        rule.onNodeWithText(BODY_TEXT).assertIsDisplayed()
        rule.onNodeWithTag(READER_LOADING_TAG).assertDoesNotExist()
    }

    private fun hasText(text: String): Boolean =
        rule.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun `unavailable URL-less content has an honest fallback without a browser action`() {
        showBody(ReaderModeState.ContentNotAvailable(url = "", id = "missing-body", isBookmarked = false))

        rule.onNodeWithText(EnFeedFlowStrings.readerModeNoContentTitle).assertIsDisplayed()
        rule.onNodeWithText(EnFeedFlowStrings.readerModeFallbackOpenBrowserButton).assertDoesNotExist()
    }

    @Test
    fun `unavailable web content offers its actual browser destination`() {
        val opened = mutableListOf<String>()
        showBody(
            ReaderModeState.ContentNotAvailable(url = ARTICLE_URL, id = "web-fallback", isBookmarked = false),
            onOpenInBrowser = opened::add,
        )

        rule.onNodeWithText(EnFeedFlowStrings.readerModeFallbackTitle).assertIsDisplayed()
        rule.onNodeWithText(EnFeedFlowStrings.readerModeFallbackOpenBrowserButton).performClick()
        rule.runOnIdle { assertEquals(listOf(ARTICLE_URL), opened) }
    }

    @Test
    fun `URL-less feed content renders while URL-specific toolbar actions stay hidden`() {
        showToolbar(success(url = ""))

        rule.onNodeWithContentDescription(EnFeedFlowStrings.readerContentSourceFeed).assertDoesNotExist()
        rule.onNodeWithContentDescription(EnFeedFlowStrings.readerModeBrowserButtonContentDescription)
            .assertDoesNotExist()
        rule.onNodeWithContentDescription(EnFeedFlowStrings.menuShare).assertDoesNotExist()
        rule.onNodeWithContentDescription(EnFeedFlowStrings.readerModeTextSettings).assertIsDisplayed()
    }

    @Test
    fun `eligible feed source toggle exposes the current source and invokes its callback`() {
        var toggles = 0
        showToolbar(success(), onToggleContentSource = { toggles++ })

        val source = rule.onNodeWithContentDescription(EnFeedFlowStrings.readerContentSourceFeed)
        source.assertIsSelected()
        source.performClick()
        rule.runOnIdle { assertEquals(1, toggles) }
    }

    @Test
    fun `ineligible source toggle remains absent when the shared state forbids it`() {
        showToolbar(success().copy(readerModeData = success().readerModeData.copy(canToggleContentSource = false)))
        rule.onNodeWithContentDescription(EnFeedFlowStrings.readerContentSourceFeed).assertDoesNotExist()
    }

    @Test
    fun `inline svg markup is left out instead of shown as text`() {
        val content = "$BODY_TEXT\n\n<svg version=\"1.1\" viewBox=\"0 0 10 10\"><path d=\"M0,0\"></path></svg>" +
            "\n\nAfter the logo."
        val state = success()
        showBody(state.copy(readerModeData = state.readerModeData.copy(content = content)))
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithText("After the logo.", substring = true).fetchSemanticsNodes().isNotEmpty()
        }

        rule.onNodeWithText(BODY_TEXT, substring = true).assertIsDisplayed()
        rule.onAllNodesWithText("<svg", substring = true, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun `an image without alt text that fails to load links with a label instead of its URL`() {
        val imageUrl = "file:///feedflow-missing-image.avif"
        val state = success()
        showBody(
            state.copy(readerModeData = state.readerModeData.copy(content = "$BODY_TEXT\n\n![]($imageUrl)")),
            imageLoader = failingImageLoader,
        )
        // While loading, Jewel's inline placeholder text is the raw `![Open image](url)`, holding both the label
        // and the URL, so wait for the failed-image link to replace it.
        rule.waitUntil(timeoutMillis = 5_000) {
            hasText(EnFeedFlowStrings.readerModeUnnamedImageLink) && !hasText(imageUrl)
        }

        rule.onAllNodesWithText(imageUrl, substring = true).assertCountEquals(0)
    }

    @Test
    fun `only images without alt text get the default label`() {
        val markdown = "![](a.avif) ![ ](b.avif) ![Kept](c.avif) [](d.html)"

        assertEquals(
            "![Open image](a.avif) ![Open image](b.avif) ![Kept](c.avif) [](d.html)",
            markdown.withDefaultImageAlt("Open image"),
        )
    }

    @Test
    fun `svg tags written as text or code stay in the article while real svg is left out`() {
        val kept = """
            Use `<svg>` to start.

            This paragraph sits between the two mentions.

            Close with `</svg>`.

            ```html
            <svg width="1">
            </svg>
            ```

            Type \<svg> by hand, then \</svg>.
        """.trimIndent()
        val markdown = "$kept\n\nA logo <svg viewBox=\"0 0 1 1\"><path d=\"M0,0\"></path></svg> inline.\n\n" +
            "<svg viewBox=\"0 0 1 1\"><rect></rect></svg>\n\nEnd."

        assertEquals("$kept\n\nA logo  inline.\n\n\n\nEnd.", markdown.withoutInlineSvg())
    }

    @Test
    fun `right-to-left article lays out from the right edge in a left-to-right app`() {
        val state = success()
        showBody(
            state.copy(
                readerModeData = state.readerModeData.copy(title = RTL_TITLE, content = RTL_BODY),
            ),
        )
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithText(RTL_BODY, substring = true).fetchSemanticsNodes().isNotEmpty()
        }

        val document = rule.onNodeWithTag(READER_DOCUMENT_TAG).fetchSemanticsNode().boundsInRoot
        listOf(RTL_TITLE, RTL_BODY).forEach { text ->
            val bounds = rule.onNodeWithText(text, substring = true).fetchSemanticsNode().boundsInRoot
            assertTrue(
                bounds.right - bounds.left < document.width / 2,
                "Fixture text must stay on one short line, got $bounds in $document",
            )
            assertTrue(
                bounds.center.x > document.center.x,
                "Right-to-left text must start at the right edge, got $bounds in $document",
            )
        }
    }

    @Test
    fun `the article title can be selected and copied`() {
        val clipboard = TestClipboard()
        val title = "A title worth copying"
        val state = success()
        showBody(state.copy(readerModeData = state.readerModeData.copy(title = title)), clipboard = clipboard)
        val node = rule.onNodeWithText(title)
        val layouts = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val first = layouts.single().getBoundingBox(0)
        val last = layouts.single().getBoundingBox(title.lastIndex)

        node.performMouseInput {
            dragAndDrop(start = Offset(first.left, first.center.y), end = Offset(last.right, last.center.y))
        }
        val shortcutKey = if (getDesktopOS().isMacOs()) Key.MetaLeft else Key.CtrlLeft
        node.performKeyInput {
            keyDown(shortcutKey)
            pressKey(Key.C)
            keyUp(shortcutKey)
        }
        rule.waitForIdle()

        assertEquals(title, clipboard.text)
    }

    private fun showBody(
        state: ReaderModeState,
        onOpenInBrowser: (String) -> Unit = {},
        imageLoader: ImageLoader = this.imageLoader,
        clipboard: Clipboard = TestClipboard(),
    ) {
        rule.setContent {
            CompositionLocalProvider(
                LocalFeedFlowStrings provides EnFeedFlowStrings,
                LocalClipboard provides clipboard,
            ) {
                FeedFlowTheme(darkTheme = false, useOledTheme = false) {
                    DesktopReaderContent(
                        state = state,
                        fontSize = ReaderModeDefaults.FONT_SIZE,
                        lineHeight = ReaderModeDefaults.LINE_HEIGHT,
                        imageLoader = imageLoader,
                        onOpenInBrowser = onOpenInBrowser,
                        onHoveredLinkChange = {},
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }

    private fun showToolbar(state: ReaderModeState, onToggleContentSource: () -> Unit = {}) {
        rule.setContent {
            CompositionLocalProvider(LocalFeedFlowStrings provides EnFeedFlowStrings) {
                FeedFlowTheme(darkTheme = false, useOledTheme = false) {
                    ReaderModeToolbar(
                        readerModeState = state,
                        fontSize = ReaderModeDefaults.FONT_SIZE,
                        lineHeight = ReaderModeDefaults.LINE_HEIGHT,
                        navigateBack = {},
                        showBackButton = false,
                        onToggleDetailFullscreen = null,
                        isDetailFullscreen = false,
                        openInBrowser = {},
                        onShareClick = {},
                        onArchiveClick = {},
                        onCommentsClick = {},
                        onFontSizeChange = {},
                        onLineHeightChange = {},
                        isBookmarked = false,
                        onToggleBookmark = {},
                        onToggleContentSource = onToggleContentSource,
                        articleReportState = ArticleReportUiState(),
                        onReportArticle = {},
                    )
                }
            }
        }
    }

    @After
    fun closeImageLoader() {
        imageLoader.shutdown()
        failingImageLoader.shutdown()
    }

    private fun success(url: String = ARTICLE_URL) = ReaderModeState.Success(
        ReaderModeData(
            id = FeedItemId("reader-content-test"),
            title = "Reader fixture",
            content = BODY_TEXT,
            url = url,
            baseUrl = "https://example.com",
            fontSize = ReaderModeDefaults.FONT_SIZE,
            lineHeight = ReaderModeDefaults.LINE_HEIGHT,
            isBookmarked = false,
            shownContentSource = ShownContentSource.FEED,
            canToggleContentSource = true,
        ),
    )

    private companion object {
        const val BODY_TEXT = "Content retained from the feed."
        const val ARTICLE_URL = "https://example.com/article"
        const val RTL_TITLE = "خبر فوری"
        const val RTL_BODY = "متن کوتاه مقاله"
    }
}

// Fewer than 300ms of frames, so the header must appear before the spinner delay elapses.
private const val HEADER_FRAME_BUDGET = 15

private val LOADING_ARTICLE = FeedItemUrlInfo(
    id = "loading-article",
    url = "https://example.com/loading",
    title = "Loading article title",
    isBookmarked = false,
    articleOpenMode = ArticleOpenMode.DEFAULT,
    commentsUrl = null,
    feedSourceTitle = "Example feed",
)

package com.prof18.feedflow.desktop.reaadermode

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.text.TextLayoutResult
import coil3.ImageLoader
import coil3.PlatformContext
import com.prof18.feedflow.core.model.ThemeMode
import com.prof18.feedflow.desktop.ui.components.FeedFlowTheme
import com.prof18.feedflow.i18n.EnFeedFlowStrings
import com.prof18.feedflow.shared.domain.readerLineHeightToTextLineHeightSp
import org.jetbrains.jewel.foundation.theme.JewelTheme
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.awt.image.BufferedImage
import javax.imageio.ImageIO
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(Parameterized::class)
class DesktopReaderMarkdownTest(private val theme: ThemeMode) {
    @get:Rule
    val rule = createComposeRule()

    @get:Rule
    val files = TemporaryFolder()

    private val imageLoader = ImageLoader.Builder(PlatformContext.INSTANCE).build()

    @Test
    fun `renders representative markdown blocks and inline extensions in every desktop theme`() {
        rule.setContent {
            FeedFlowTheme(darkTheme = theme != ThemeMode.LIGHT, useOledTheme = theme == ThemeMode.OLED) {
                DesktopReaderMarkdown(
                    markdown = REPRESENTATIVE_MARKDOWN,
                    fontSize = FONT_SIZE,
                    lineHeight = LINE_HEIGHT,
                    imageLoader = imageLoader,
                    onUrlClick = {},
                    onHoveredLinkChange = {},
                )
            }
        }

        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithText("Markdown heading").fetchSemanticsNodes().isNotEmpty()
        }
        listOf(
            "Markdown heading",
            "A paragraph with readable text.",
            "val answer = 42",
            "A quoted sentence.",
            "Table cell",
            "removed text",
            "https://autolink.example",
        ).forEach { text ->
            rule.onNodeWithText(text).assertIsDisplayed()
        }
    }

    @Test
    fun `renders a code block with a very long string literal as plain text in every desktop theme`() {
        val longLiteral = "{\"data\": \"${"a".repeat(200_000)}\"}"
        rule.setContent {
            FeedFlowTheme(darkTheme = theme != ThemeMode.LIGHT, useOledTheme = theme == ThemeMode.OLED) {
                DesktopReaderMarkdown(
                    markdown = "Before the payload.\n\n```json\n$longLiteral\n```",
                    fontSize = FONT_SIZE,
                    lineHeight = LINE_HEIGHT,
                    imageLoader = imageLoader,
                    onUrlClick = {},
                    onHoveredLinkChange = {},
                )
            }
        }

        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithText("Before the payload.").fetchSemanticsNodes().isNotEmpty()
        }
        // Highlighting runs on Dispatchers.Default, outside what waitForIdle tracks: give it time to finish
        // so an overflow there is rethrown into the composition before the assertion.
        Thread.sleep(2_000)
        rule.waitForIdle()
        rule.onNodeWithText(longLiteral).assertIsDisplayed()
    }

    @Test
    fun `applies the selected reader font size and line height in every desktop theme`() {
        val expectedLineHeight = readerLineHeightToTextLineHeightSp(FONT_SIZE, LINE_HEIGHT)
        rule.setContent {
            FeedFlowTheme(darkTheme = theme != ThemeMode.LIGHT, useOledTheme = theme == ThemeMode.OLED) {
                DesktopReaderMarkdown(
                    markdown = TYPOGRAPHY_MARKDOWN,
                    fontSize = FONT_SIZE,
                    lineHeight = LINE_HEIGHT,
                    imageLoader = imageLoader,
                    onUrlClick = {},
                    onHoveredLinkChange = {},
                )
            }
        }

        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithText("Typography sample").fetchSemanticsNodes().isNotEmpty()
        }
        val layouts = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText("Typography sample")
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val paragraphStyle = layouts.single().layoutInput.style
        assertEquals(FONT_SIZE.toFloat(), paragraphStyle.fontSize.value)
        assertEquals(expectedLineHeight.toFloat(), paragraphStyle.lineHeight.value)
    }

    @Test
    fun `clicking and hovering a markdown link report its destination in every desktop theme`() {
        val clickedUrls = mutableListOf<String>()
        val hoveredUrls = mutableListOf<String?>()
        rule.setContent {
            FeedFlowTheme(darkTheme = theme != ThemeMode.LIGHT, useOledTheme = theme == ThemeMode.OLED) {
                DesktopReaderMarkdown(
                    markdown = "[Open article](https://example.com/article)",
                    fontSize = FONT_SIZE,
                    lineHeight = LINE_HEIGHT,
                    imageLoader = imageLoader,
                    onUrlClick = clickedUrls::add,
                    onHoveredLinkChange = hoveredUrls::add,
                )
            }
        }

        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithText("Open article").fetchSemanticsNodes().isNotEmpty()
        }
        val link = rule.onNodeWithText("Open article")
        link.assertIsDisplayed()
        val layouts = mutableListOf<TextLayoutResult>()
        link.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val linkPosition = layouts.single().getBoundingBox(LINK_CHARACTER_OFFSET).center
        link.performMouseInput { moveTo(linkPosition) }
        rule.waitForIdle()
        assertTrue(hoveredUrls.contains("https://example.com/article"), "Hover callbacks were $hoveredUrls")

        link.performMouseInput { click(linkPosition) }
        rule.runOnIdle {
            assertEquals(listOf("https://example.com/article"), clickedUrls)
        }
    }

    @Test
    fun `small headings and heading links retain readable theme colors`() {
        var background = Color.Transparent
        rule.setContent {
            FeedFlowTheme(darkTheme = theme != ThemeMode.LIGHT, useOledTheme = theme == ThemeMode.OLED) {
                background = JewelTheme.globalColors.panelBackground
                DesktopReaderMarkdown(
                    markdown = "###### Small heading\n\n# [Heading link](https://example.com/heading)",
                    fontSize = FONT_SIZE,
                    lineHeight = LINE_HEIGHT,
                    imageLoader = imageLoader,
                    onUrlClick = {},
                    onHoveredLinkChange = {},
                )
            }
        }
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithText("Small heading").fetchSemanticsNodes().isNotEmpty()
        }
        val smallLayouts = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText("Small heading")
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(smallLayouts) }
        assertTrue(contrast(smallLayouts.single().layoutInput.style.color, background) >= MIN_CONTRAST)
        val linkLayouts = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText("Heading link")
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(linkLayouts) }
        val text = linkLayouts.single().layoutInput.text
        val link = text.getLinkAnnotations(0, text.length).single().item
        val linkColor = requireNotNull(link.styles?.style).color
        assertTrue(
            contrast(linkColor, background) >= MIN_CONTRAST,
            "Heading link contrast ${contrast(linkColor, background)}",
        )
    }

    private fun contrast(foreground: Color, background: Color): Double {
        val first = foreground.compositeOver(background).luminance().toDouble()
        val second = background.luminance().toDouble()
        return (maxOf(first, second) + LUMINANCE_OFFSET) / (minOf(first, second) + LUMINANCE_OFFSET)
    }

    @Test
    fun `Coil image extension displays a local fixture without network access`() {
        val file = files.newFile("reader-image.png")
        ImageIO.write(
            BufferedImage(FIXTURE_WIDTH, FIXTURE_HEIGHT, BufferedImage.TYPE_INT_RGB),
            "png",
            file,
        )
        rule.setContent {
            FeedFlowTheme(darkTheme = theme != ThemeMode.LIGHT, useOledTheme = theme == ThemeMode.OLED) {
                DesktopReaderMarkdown(
                    markdown = "![Fixture alt text](${file.toPath().toUri()} \"Fixture image\")",
                    fontSize = FONT_SIZE,
                    lineHeight = LINE_HEIGHT,
                    imageLoader = imageLoader,
                    onUrlClick = {},
                    onHoveredLinkChange = {},
                )
            }
        }
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithContentDescription("Fixture image").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithContentDescription("Fixture image").assertIsDisplayed()
    }

    @Test
    fun `a details block hides its body until the summary is clicked`() {
        setMarkdown(
            """
            <details>
            <summary>Why List&lt;T&gt; &amp; not Set?</summary>

            Hidden **bold** answer.

            </details>

            After the block.
            """.trimIndent(),
        )
        awaitText("After the block.")
        rule.onNodeWithText("Hidden bold answer.").assertDoesNotExist()

        rule.onNodeWithText("Why List<T> & not Set?").performClick()
        rule.onNodeWithText("Hidden bold answer.").assertIsDisplayed()

        rule.onNodeWithText("Why List<T> & not Set?").performClick()
        rule.onNodeWithText("Hidden bold answer.").assertDoesNotExist()
        rule.onNodeWithText("After the block.").assertIsDisplayed()
    }

    @Test
    fun `nested details and quoted code keep the outer block together`() {
        setMarkdown(
            """
            > <details open>
            > <summary>Outer</summary>
            >
            > ```html
            > </details>
            > ```
            >
            > <details>
            > <summary>Inner</summary>
            >
            > Inner answer.
            >
            > </details>
            >
            > Outer ending.
            >
            > </details>

            After the block.
            """.trimIndent(),
        )
        awaitText("After the block.")
        rule.onNodeWithText("</details>").assertIsDisplayed()
        rule.onNodeWithText("Outer ending.").assertIsDisplayed()
        rule.onNodeWithText("Inner answer.").assertDoesNotExist()

        rule.onNodeWithText("Inner").performClick()
        rule.onNodeWithText("Inner answer.").assertIsDisplayed()

        rule.onNodeWithText("Outer").performClick()
        rule.onNodeWithText("Outer ending.").assertDoesNotExist()
        rule.onNodeWithText("After the block.").assertIsDisplayed()
    }

    @Test
    fun `a details summary keeps its label when it contains unicode line separators`() {
        setMarkdown("<details>\n<summary>One\u2028two\u0085three</summary>\n\nBody.\n\n</details>")

        awaitText("One\u2028two\u0085three")
    }

    @Test
    fun `a details block without a summary gets a default label`() {
        setMarkdown("<details>\n\nBody.\n\n</details>")
        awaitText(EnFeedFlowStrings.readerModeDetailsDefaultSummary)
        rule.onNodeWithText("Body.").assertDoesNotExist()

        rule.onNodeWithText(EnFeedFlowStrings.readerModeDetailsDefaultSummary).performClick()
        rule.onNodeWithText("Body.").assertIsDisplayed()
    }

    @Test
    fun `keyboard focus on a details summary draws a readable outline`() {
        setMarkdown("<details>\n<summary>Summary</summary>\n\nBody.\n\n</details>")
        awaitText("Summary")
        val summary = rule.onNodeWithText("Summary")

        summary.requestFocus()
        rule.waitForIdle()

        val edge = summary.captureToImage().toPixelMap().let { it[it.width / 2, 0] }
        val outlineContrast = contrast(edge, readerBackground)
        assertTrue(outlineContrast >= MIN_FOCUS_CONTRAST, "Contrast $outlineContrast")
    }

    private var readerBackground = Color.Transparent

    private fun setMarkdown(markdown: String) {
        rule.setContent {
            FeedFlowTheme(darkTheme = theme != ThemeMode.LIGHT, useOledTheme = theme == ThemeMode.OLED) {
                readerBackground = JewelTheme.globalColors.panelBackground
                DesktopReaderMarkdown(
                    markdown = markdown,
                    fontSize = FONT_SIZE,
                    lineHeight = LINE_HEIGHT,
                    imageLoader = imageLoader,
                    onUrlClick = {},
                    onHoveredLinkChange = {},
                )
            }
        }
    }

    private fun awaitText(text: String) {
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @After
    fun closeImageLoader() {
        imageLoader.shutdown()
    }

    companion object {
        private const val FONT_SIZE = 22
        private const val LINK_CHARACTER_OFFSET = 3
        private const val FIXTURE_WIDTH = 40
        private const val FIXTURE_HEIGHT = 24
        private const val MIN_CONTRAST = 4.5
        private const val MIN_FOCUS_CONTRAST = 3.0
        private const val LUMINANCE_OFFSET = 0.05
        private const val LINE_HEIGHT = 3

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun parameters(): List<Array<Any>> = listOf(ThemeMode.LIGHT, ThemeMode.DARK, ThemeMode.OLED)
            .map { arrayOf(it) }

        private const val TYPOGRAPHY_MARKDOWN = "Typography sample"

        private val REPRESENTATIVE_MARKDOWN = """
            # Markdown heading

            A paragraph with readable text.

            ```kotlin
            val answer = 42
            ```

            > A quoted sentence.

            | Column | Value |
            | --- | --- |
            | Table cell | Present |

            ~~removed text~~

            https://autolink.example
        """.trimIndent()
    }
}

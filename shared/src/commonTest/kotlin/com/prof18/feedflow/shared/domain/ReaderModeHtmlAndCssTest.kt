package com.prof18.feedflow.shared.domain

import com.prof18.feedflow.core.model.ReaderFontFamily
import com.prof18.feedflow.core.model.ReaderModeDefaults
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReaderModeHtmlAndCssTest {

    @Test
    fun `reader document uses the article language instead of hardcoded English`() {
        val italian = getReaderModeStyledHtml(null, "<p>Ciao</p>", fontSize = 16, languageTag = "it-IT")
        assertTrue(italian.contains("<html lang=\"it-IT\""))
        val unknown = getReaderModeStyledHtml(null, "<p>Article</p>", fontSize = 16)
        assertFalse(unknown.contains("<html lang=\"en\""))
        val unsafe = getReaderModeStyledHtml(null, "body", fontSize = 16, languageTag = "it\" onclick=\"alert(1)")
        assertFalse(unsafe.contains("onclick"))
    }

    @Test
    fun `readerModeCss uses system font stack by default`() {
        val css = readerModeCss(colors = null, fontSize = 18, lineHeight = 0)

        assertTrue(css.contains(ReaderFontFamily.SYSTEM_FONT_STACK))
        assertFalse(css.contains("@font-face"))
    }

    @Test
    fun `readerModeCss falls back to the system stack after bundled fonts`() {
        val css = readerModeCss(
            colors = null,
            fontSize = 18,
            lineHeight = 0,
            bodyFont = ReaderFontFamily.LITERATA,
            headlineFont = ReaderFontFamily.IBM_PLEX_SANS,
        )

        assertTrue(css.contains("font-family: 'FeedFlow Literata', -apple-system"))
        assertTrue(css.contains("font-family: 'FeedFlow IBM Plex Sans', -apple-system"))
    }

    @Test
    fun `readerFontFamilyJs updates body and headline families with fallback`() {
        val js = readerFontFamilyJs(ReaderFontFamily.ATKINSON_HYPERLEGIBLE_NEXT, ReaderFontFamily.SOURCE_SERIF_4)

        assertTrue(js.contains("__feedflow_font_family_style"))
        assertTrue(js.contains("FeedFlow Atkinson Hyperlegible Next"))
        assertTrue(js.contains("FeedFlow Source Serif 4"))
        assertTrue(js.contains("-apple-system"))
    }

    @Test
    fun `readerModeCss sizes the article title on its own`() {
        val css = readerModeCss(colors = null, fontSize = 18, lineHeight = 0, titleFontSize = 24)

        assertTrue(css.contains("body > h1 {\n    font-size: 24px;"))
    }

    @Test
    fun `readerModeCss uses the default title size`() {
        val css = readerModeCss(colors = null, fontSize = 18, lineHeight = 0)

        assertTrue(css.contains("font-size: ${ReaderModeDefaults.TITLE_FONT_SIZE}px;"))
    }

    @Test
    fun `readerTitleFontSizeJs restyles only the article title`() {
        val js = readerTitleFontSizeJs(28)

        assertTrue(js.contains("__feedflow_title_font_size_style"))
        assertTrue(js.contains("body > h1 { font-size: 28px; }"))
    }

    @Test
    fun `unknown or missing stored font names map to system`() {
        assertEquals(ReaderFontFamily.SYSTEM, ReaderFontFamily.fromStorageName("OUTFIT"))
        assertEquals(ReaderFontFamily.SYSTEM, ReaderFontFamily.fromStorageName(null))
    }

    @Test
    fun `reader mode css hides images that failed to load`() {
        val css = readerModeCss(colors = null, fontSize = 18, lineHeight = 0)

        assertTrue(css.contains("img.__feedflow_image_load_failed"))
        assertTrue(css.contains("display: none !important;"))
    }

    @Test
    fun `reader mode css adds space around article images`() {
        val css = readerModeCss(colors = null, fontSize = 18, lineHeight = 0)

        assertTrue(
            css.contains(
                """
                #__content img {
                    display: block;
                    margin: 4px auto;
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `reader mode css keeps fixed-width captioned figures inside the screen`() {
        val css = readerModeCss(colors = null, fontSize = 18, lineHeight = 0)

        // WordPress writes `style="width: 760px"` on captioned figures; without a cap the
        // figure and its image overflow the column and get clipped.
        assertTrue(
            css.contains(
                """
                figure, .wp-caption {
                    margin-left: 0;
                    margin-right: 0;
                    max-width: 100%;
                    box-sizing: border-box;
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `reader mode html marks failed images as hidden`() {
        val html = getReaderModeStyledHtml(
            colors = null,
            content = "<p>Content</p><img src=\"https://example.com/missing.jpg\" width=\"1080\" height=\"1920\" />",
            fontSize = 18,
        )

        assertTrue(html.contains("image.addEventListener(\"error\""))
        assertTrue(html.contains("image.complete && image.naturalWidth === 0"))
        assertTrue(html.contains("__feedflow_image_load_failed"))
        assertTrue(html.contains("aria-hidden"))
    }

    @Test
    fun `reader mode html resizes twitter embeds from trusted widget messages`() {
        val html = getReaderModeStyledHtml(
            colors = null,
            content = """<iframe src="https://platform.twitter.com/embed/Tweet.html?id=12345"></iframe>""",
            fontSize = 18,
        )

        assertTrue(html.contains("""event.origin !== "https://platform.twitter.com"""))
        assertTrue(html.contains("""payload.method !== "twttr.private.resize"""))
        assertTrue(html.contains("frame.contentWindow === event.source"))
        assertTrue(html.contains("sourceFrame.style.height = Math.ceil(height)"))
    }

    @Test
    fun `reader mode css overrides publisher inline colours in article content`() {
        val css = readerModeCss(colors = null, fontSize = 18, lineHeight = 0)

        // Android Authority feeds wrap their TL;DR in `style="background-color: #f4f4f4"`, which
        // stayed white in dark mode while the text took the reader's light colour (issue #1800).
        assertTrue(
            css.contains(
                """
                #__content [style*="background" i]:not(svg, svg *, math, math *),
                #__content [bgcolor] {
                    background-color: transparent !important;
                }
                """.trimIndent(),
            ),
        )
        assertTrue(
            css.contains(
                """
                #__content [style*="color" i]:not(svg, svg *, math, math *, [style*="important" i], [style*="important" i] *),
                #__content font[color] {
                    color: inherit !important;
                }
                """.trimIndent(),
            ),
        )
        assertTrue(
            css.contains(
                """
                #__content a[style*="color" i]:not(svg *, math *) {
                    color: var(--reader-link) !important;
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `reader mode css does not force a twitter fallback height`() {
        val css = readerModeCss(colors = null, fontSize = 18, lineHeight = 0)

        assertTrue(
            css.contains(
                """
                iframe[src^="https://platform.twitter.com/embed/Tweet.html"] {
                    border: 0;
                }
                """.trimIndent(),
            ),
        )
        assertFalse(css.contains("height: 250px"))
    }

    @Test
    fun `reader mode css sizes video embeds responsively without a global height cap`() {
        val css = readerModeCss(colors = null, fontSize = 18, lineHeight = 0)

        assertTrue(
            css.contains(
                """
                iframe[src^="https://www.youtube-nocookie.com/embed/"],
                iframe[src^="https://www.youtube.com/embed/"],
                iframe[src^="https://player.vimeo.com/video/"] {
                    aspect-ratio: 16 / 9;
                    height: auto;
                    border: 0;
                }
                """.trimIndent(),
            ),
        )
        assertFalse(css.contains("max-height: 250px"))
    }

    @Test
    fun `reader mode css leaves ordinary iframe height unforced`() {
        val css = readerModeCss(colors = null, fontSize = 18, lineHeight = 0)

        assertTrue(
            css.contains(
                """
                iframe {
                    width: 100%;
                    max-width: 100%;
                    border-radius: 7px;
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `readerFontSizeJs sets the container font size`() {
        val js = readerFontSizeJs(18)

        assertTrue(js.contains("style.fontSize = \"18\" + \"px\""), js)
        assertTrue(js.contains("getElementById(\"container\")"), js)
    }

    @Test
    fun `readerLineHeightLabel maps steps`() {
        assertEquals("1.6", readerLineHeightLabel(1))
        assertEquals("3.0", readerLineHeightLabel(15))
    }

    @Test
    fun `readerLineHeightToCss maps steps`() {
        assertEquals("1.5", readerLineHeightToCss(0))
        assertEquals("1.6", readerLineHeightToCss(ReaderModeDefaults.LINE_HEIGHT))
        assertEquals("2.5", readerLineHeightToCss(10))
        assertEquals("3.0", readerLineHeightToCss(15))
    }

    @Test
    fun `readerModeCss includes line height rule`() {
        val defaultCss = readerModeCss(null, 18, lineHeight = ReaderModeDefaults.LINE_HEIGHT)
        assertTrue(defaultCss.contains("line-height: 1.6"))

        val spacedCss = readerModeCss(null, 18, lineHeight = 5)
        assertTrue(spacedCss.contains("line-height: 2.0"))
    }

    @Test
    fun `readerModeCss visually separates semantic callouts`() {
        val css = readerModeCss(null, 18, lineHeight = ReaderModeDefaults.LINE_HEIGHT)

        assertTrue(css.contains("aside.callout[data-callout]"))
        assertTrue(css.contains(".callout-content"))
        assertTrue(css.contains(".callout-media"))
        assertTrue(css.contains(".callout-label"))
        assertTrue(css.contains(".callout-title"))
        assertTrue(css.contains("grid-template-columns: 96px minmax(0, 1fr)"))
        assertTrue(css.contains("border-left: 0.3em solid var(--reader-link)"))
    }

    @Test
    fun `audio banner is omitted for ordinary reader content`() {
        val html = getReaderModeStyledHtml(
            colors = null,
            content = "<p>Content</p>",
            fontSize = 18,
            title = "Article",
        )

        assertTrue(html.contains("<h1>Article</h1>"))
        assertTrue(html.contains("<p>Content</p>"))
        assertFalse(html.contains("reader_audio_banner"))
        assertFalse(html.contains("reader_open_audio"))
        assertFalse(html.contains("feedflow-audio://episode/open"))
    }

    @Test
    fun `audio banner follows heading inside content and preserves leading spacer`() {
        val banner = ReaderAudioBanner(
            title = "Episode title",
            audioLabel = "Audio",
            openAudioLabel = "Open audio",
            untitledAudioLabel = "Audio episode",
        )
        val html = getReaderModeStyledHtml(
            colors = null,
            content = "<p>Show notes</p>",
            fontSize = 18,
            title = "Article heading",
            leadingContent = "<div id=\"spacer\"></div>",
            audioBanner = banner,
        )

        assertTrue(html.indexOf("id=\"spacer\"") < html.indexOf("<h1>Article heading</h1>"))
        assertTrue(html.indexOf("<h1>Article heading</h1>") < html.indexOf("id=\"reader_audio_banner\""))
        assertTrue(html.indexOf("id=\"reader_audio_banner\"") < html.indexOf("<p>Show notes</p>"))
        val contentStart = html.indexOf("<div id=\"__content\">") + "<div id=\"__content\">".length
        assertTrue(html.substring(contentStart).trimStart().startsWith("<a id=\"reader_audio_banner\""))
        assertTrue(html.contains("href=\"feedflow-audio://episode/open\""))
        assertTrue(html.contains("id=\"reader_open_audio\""))
        assertTrue(html.contains("aria-label=\"Audio: Episode title. Open audio\""))
        assertTrue(html.contains("aria-hidden=\"true\""))
        val bannerHtml = html.substringAfter("id=\"reader_audio_banner\"")
            .substringBefore("</a>")
        assertFalse(bannerHtml.contains("https://"))
    }

    @Test
    fun `audio banner escapes labels and falls back for a blank title`() {
        val html = getReaderModeStyledHtml(
            colors = null,
            content = "<p>Show notes</p>",
            fontSize = 18,
            audioBanner = ReaderAudioBanner(
                title = "  ",
                audioLabel = "Audio <label> & more",
                openAudioLabel = "Open <audio> & more",
                untitledAudioLabel = "Episode <untitled> & more",
            ),
        )

        assertTrue(html.contains("Audio &lt;label&gt; &amp; more"))
        assertTrue(html.contains("Episode &lt;untitled&gt; &amp; more"))
        assertTrue(html.contains("Open &lt;audio&gt; &amp; more"))
        assertFalse(html.contains("Audio <label>"))
        assertFalse(html.contains("Episode <untitled>"))
    }

    @Test
    fun `audio banner escapes hostile episode title in content and accessible label`() {
        val html = getReaderModeStyledHtml(
            colors = null,
            content = "<p>Show notes</p>",
            fontSize = 18,
            audioBanner = ReaderAudioBanner(
                title = "Episode <script>alert('x')</script> & more",
                audioLabel = "Audio",
                openAudioLabel = "Open audio",
                untitledAudioLabel = "Audio episode",
            ),
        )

        assertTrue(html.contains("Episode &lt;script&gt;alert(&#39;x&#39;)&lt;/script&gt; &amp; more"))
        assertTrue(
            html.contains(
                "aria-label=\"Audio: Episode &lt;script&gt;alert(&#39;x&#39;)&lt;/script&gt; " +
                    "&amp; more. Open audio\"",
            ),
        )
        assertFalse(html.contains("<script>alert('x')</script>"))
    }

    @Test
    fun `audio banner preserves long and rtl text and declares wrapping styles`() {
        val longTitle = "א".repeat(300)
        val html = getReaderModeStyledHtml(
            colors = null,
            content = "<p>Show notes</p>",
            fontSize = 18,
            audioBanner = ReaderAudioBanner(
                title = longTitle,
                audioLabel = "Audio",
                openAudioLabel = "Open audio",
                untitledAudioLabel = "Audio episode",
            ),
        )

        assertTrue(html.contains(longTitle))
        assertTrue(html.contains("min-width: 0"))
        assertTrue(html.contains("overflow-wrap: anywhere"))
        assertTrue(html.contains("text-align: start"))
        assertTrue(html.contains("min-height: 44px"))
        assertTrue(html.contains(":focus-visible"))
    }

    @Test
    fun `getReaderModeStyledHtml includes line height`() {
        val html = getReaderModeStyledHtml(
            colors = null,
            content = "<p>Content</p>",
            fontSize = 18,
            lineHeight = 3,
        )

        assertTrue(html.contains("line-height: 1.8"))
    }

    @Test
    fun `getReaderModeStyledHtml includes an escaped article title`() {
        val html = getReaderModeStyledHtml(
            colors = null,
            content = "<p>Content</p>",
            fontSize = 18,
            title = "Title <with> & symbols",
            imageUrl = "https://example.com/hero.jpg",
            leadingContent = "<div id=\"spacer\"></div>",
            siteName = "Example & Site",
        )

        assertTrue(html.contains("<h1>Title &lt;with&gt; &amp; symbols</h1>"))
        assertTrue(html.contains("<img class=\"__hero\" src=\"https://example.com/hero.jpg\""))
        assertTrue(html.contains("<h4>Example &amp; Site</h4>"))
        assertTrue(html.indexOf("id=\"spacer\"") < html.indexOf("<h1>"))
    }

    @Test
    fun `feed hero is not duplicated when content has a leading image`() {
        val html = getReaderModeStyledHtml(
            colors = null,
            content = "<p><img src=\"https://example.com/hero.jpg\" style=\"float: left\">Article body</p>",
            fontSize = 18,
            imageUrl = "https://example.com/hero.jpg",
            siteName = "Example Site",
        )

        assertTrue(html.contains("<h4>Example Site</h4><p><img"))
        assertTrue(html.contains("float: left"))
        assertTrue(!html.contains("class=\"__hero\""))
    }

    @Test
    fun `feed hero is not injected when content has a different leading image`() {
        val html = getReaderModeStyledHtml(
            colors = null,
            content = "<p><img src=\"https://example.com/diagram.jpg\">Article body</p>",
            fontSize = 18,
            imageUrl = "https://example.com/hero.jpg",
        )

        assertTrue(html.contains("https://example.com/diagram.jpg"))
        assertTrue(!html.contains("class=\"__hero\""))
    }

    @Test
    fun `feed hero is not duplicated when responsive markup pushes image past initial html`() {
        val responsiveMarkup = "<source srcset=\"hero.webp 400w\">".repeat(40)
        val html = getReaderModeStyledHtml(
            colors = null,
            content = "<figure><picture>$responsiveMarkup<img src=\"https://example.com/hero.jpg\"></picture></figure>",
            fontSize = 18,
            imageUrl = "https://example.com/hero.jpg",
        )

        assertTrue(html.contains("https://example.com/hero.jpg"))
        assertTrue(!html.contains("class=\"__hero\""))
    }

    @Test
    fun `feed hero is not duplicated when a long summary heading precedes the leading image`() {
        val summary = "A long article summary that introduces the story before its lead image. ".repeat(5)
        val html = getReaderModeStyledHtml(
            colors = null,
            content = "<h2>$summary</h2>" +
                "<figure><img src=\"https://example.com/hero.jpg\"></figure>" +
                "<p>Article body</p>",
            fontSize = 18,
            imageUrl = "https://example.com/hero.jpg",
        )

        assertTrue(summary.length > 200)
        assertTrue(html.contains(summary))
        assertTrue(html.contains("https://example.com/hero.jpg"))
        assertFalse(html.contains("class=\"__hero\""))
    }

    @Test
    fun `feed hero is retained when first content image follows article prose`() {
        val html = getReaderModeStyledHtml(
            colors = null,
            content = "<p>${"Article prose before an inline diagram. ".repeat(8)}</p>" +
                "<img src=\"https://example.com/diagram.jpg\">",
            fontSize = 18,
            imageUrl = "https://example.com/hero.jpg",
        )

        assertTrue(html.contains("class=\"__hero\""))
        assertTrue(html.contains("https://example.com/diagram.jpg"))
    }

    @Test
    fun `readerModeCss fits inline svg images to the reader width`() {
        val css = readerModeCss(colors = null, fontSize = 18, lineHeight = 0)

        assertTrue(css.contains("#__content svg {\n    max-width: 100% !important;\n    height: auto !important;"))
    }

    @Test
    fun `getReaderModeStyledHtml shows author next to site name and omits blank author`() {
        val withBoth = getReaderModeStyledHtml(
            colors = null,
            content = "<p>Body</p>",
            fontSize = 18,
            siteName = "Example Site",
            author = "  Jane <Doe>  ",
        )
        assertTrue(withBoth.contains("<h4>Example Site • Jane &lt;Doe&gt;</h4>"))

        val authorOnly = getReaderModeStyledHtml(
            colors = null,
            content = "<p>Body</p>",
            fontSize = 18,
            siteName = null,
            author = "Jane Doe",
        )
        assertTrue(authorOnly.contains("<h4>Jane Doe</h4>"))

        val blankAuthor = getReaderModeStyledHtml(
            colors = null,
            content = "<p>Body</p>",
            fontSize = 18,
            siteName = "Example Site",
            author = "   ",
        )
        assertTrue(blankAuthor.contains("<h4>Example Site</h4>"))
    }
}

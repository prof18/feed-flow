package com.prof18.feedflow.shared.domain.parser

import com.prof18.feedflow.shared.domain.HtmlRetriever
import com.prof18.feedflow.shared.domain.ReaderContentLanguage
import com.prof18.feedflow.shared.domain.feeditem.ArticleParseResult
import com.prof18.feedflow.shared.test.testLogger
import com.prof18.feedflow.shared.test.unexpectedRequestHttpClient
import com.prof18.klead.KleadOutput
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KleadArticleContentParserTest {

    @Test
    fun `HTML reader keeps the original page language after Klead extraction`() = runTest {
        val worker = worker(
            html = articleHtml.replace("<html>", "<html lang='it-IT'>"),
            contentFormat = KleadOutput.HTML,
        )
        val content = assertNotNull(worker.parse("https://example.com/italian-article"))
        assertEquals("it-IT", ReaderContentLanguage.fromCachedContent(content))
        assertTrue(content.contains("Klead extracts article prose"))
    }

    @Test
    fun `returns the article Markdown without reader decorations`() = runTest {
        val worker = worker(html = articleHtml)

        val content = assertNotNull(worker.parse("https://example.com/articles/klead"))

        assertFalse(content.startsWith("# Klead Reader Mode"), content)
        assertFalse(content.contains("**Example Daily**"), content)
        assertTrue(content.contains("Klead extracts article prose"), content)
        assertTrue(content.contains("**Markdown emphasis**"), content)
    }

    @Test
    fun `returns the article HTML without reader decorations`() = runTest {
        val worker = worker(html = articleHtml, contentFormat = KleadOutput.HTML)

        val content = assertNotNull(worker.parse("https://example.com/articles/klead-html"))

        assertFalse(content.contains("<h1>Klead Reader Mode</h1>"), content)
        assertFalse(content.contains("<h4>Example Daily</h4>"), content)
        assertTrue(content.contains("<strong>Markdown emphasis</strong>"), content)
    }

    @Test
    fun `rejects short extracted content`() = runTest {
        val worker = worker(
            html = "<html><body><article><p>Too short.</p></article></body></html>",
        )

        assertNull(worker.parse("https://example.com/short"))
    }

    @Test
    fun `keeps short content chosen by a site profile`() = runTest {
        val worker = worker(html = redditPostHtml(body = "<p>Seed: 12345. Good luck!</p>"))

        val content = assertNotNull(worker.parse(REDDIT_POST_URL))

        assertTrue(content.contains("Seed: 12345. Good luck!"), content)
    }

    @Test
    fun `keeps an image-only post chosen by a site profile`() = runTest {
        val worker = worker(
            html = redditPostHtml(
                media = "<div slot=\"post-media-container\">" +
                    "<img data-post-media-primary src=\"https://i.redd.it/puzzle.png\"></div>",
            ),
        )

        val content = assertNotNull(worker.parse(REDDIT_POST_URL))

        assertTrue(content.contains("https://i.redd.it/puzzle.png"), content)
    }

    @Test
    fun `link and image urls do not count towards the Markdown minimum length`() = runTest {
        val longUrl = "https://example.com/" + "a".repeat(300)
        val worker = worker(
            html = "<html><body><article><p><a href=\"$longUrl\">Tiny link</a></p>" +
                "<p><img src=\"$longUrl.png\" alt=\"\"></p></article></body></html>",
        )

        assertNull(worker.parse("https://example.com/links-only"))
    }

    @Test
    fun `returns null when the page cannot be fetched`() = runTest {
        val worker = KleadArticleContentParser(
            contentFormat = KleadOutput.MARKDOWN,
            htmlRetriever = htmlRetriever(html = "", status = HttpStatusCode.NotFound),
            googleNewsUrlResolver = unusedGoogleNewsResolver(),
            logger = testLogger,
        )

        assertNull(worker.parse("https://example.com/missing"))
    }

    @Test
    fun `prepare converts feed html to markdown`() = runTest {
        val markdown = markdownWorker().prepareFeedContent(
            html = "<p>First <strong>bold</strong> paragraph with " +
                "<a href=\"https://example.com/link\">a link</a>.</p>" +
                "<h2>Section</h2><ul><li>One</li><li>Two</li></ul>",
            baseUrl = "https://example.com/post",
        )

        assertTrue("**bold**" in markdown, markdown)
        assertTrue("[a link](https://example.com/link)" in markdown, markdown)
        assertTrue("## Section" in markdown, markdown)
        assertTrue("One" in markdown && "Two" in markdown, markdown)
        assertFalse("<p>" in markdown, markdown)
    }

    @Test
    fun `prepare keeps short feed content`() = runTest {
        val markdown = markdownWorker().prepareFeedContent(
            html = "<p>Short note.</p>",
            baseUrl = "https://example.com/post",
        )

        assertTrue("Short note." in markdown, markdown)
        assertFalse("<p>" in markdown, markdown)
    }

    @Test
    fun `prepare keeps image-only feed content`() = runTest {
        val markdown = markdownWorker().prepareFeedContent(
            html = "<img src=\"https://example.com/photo.jpg\" alt=\"Photo\">",
            baseUrl = "https://example.com/post",
        )

        assertTrue("https://example.com/photo.jpg" in markdown, markdown)
        assertFalse("<img" in markdown, markdown)
    }

    @Test
    fun `prepare resolves relative urls against the base url`() = runTest {
        val markdown = markdownWorker().prepareFeedContent(
            html = "<p>Read <a href=\"/more\">more</a> of this longer paragraph about the topic.</p>" +
                "<p><img src=\"images/pic.png\" alt=\"Pic\"></p>",
            baseUrl = "https://example.com/blog/post",
        )

        assertTrue("https://example.com/more" in markdown, markdown)
        assertTrue("https://example.com/blog/images/pic.png" in markdown, markdown)
    }

    @Test
    fun `prepare uses lazy-loaded image sources`() = runTest {
        val markdown = markdownWorker().prepareFeedContent(
            html = "<p>Some text around a lazy image in the feed body.</p>" +
                "<img src=\"data:image/gif;base64,R0lGODlhAQABAAAAACw=\" data-src=\"https://example.com/lazy.jpg\">",
            baseUrl = "https://example.com/post",
        )

        assertTrue("https://example.com/lazy.jpg" in markdown, markdown)
    }

    @Test
    fun `prepare works without a base url`() = runTest {
        val markdown = markdownWorker().prepareFeedContent(
            html = "<p>No base url here.</p>",
            baseUrl = null,
        )

        assertTrue("No base url here." in markdown, markdown)
    }

    @Test
    fun `feed html is returned untouched for HTML output`() = runTest {
        val html = "<p>Some <em>feed</em> html &amp; entities</p>"

        val prepared = worker(html = "", contentFormat = KleadOutput.HTML)
            .prepareFeedContent(html = html, baseUrl = "https://example.com")

        assertEquals(html, prepared)
    }

    @Test
    fun `HTML feed content keeps its markup and uses Klead language metadata`() = runTest {
        val html = "<div lang='IT-it'><p>Breve testo &amp; dettagli.</p>" +
            "<aside>Contenuto aggiuntivo del feed.</aside></div>"
        val prepared = worker(html = "", contentFormat = KleadOutput.HTML)
            .prepareFeedContent(html = html, baseUrl = "https://example.com")

        assertEquals("it-IT", ReaderContentLanguage.fromCachedContent(prepared))
        assertTrue(prepared.endsWith("$html</div>"), prepared)
    }

    @Test
    fun `markdown preparation falls back to the input html when conversion yields nothing`() = runTest {
        val html = "<div></div>"

        val prepared = markdownWorker().prepareFeedContent(html = html, baseUrl = "https://example.com")

        assertEquals(html, prepared)
    }

    @Test
    fun `a challenged page is reported as a challenge`() = runTest {
        val worker = KleadArticleContentParser(
            contentFormat = KleadOutput.MARKDOWN,
            htmlRetriever = HtmlRetriever(
                logger = testLogger,
                client = challengeClient(),
                forbiddenFallbackClient = challengeClient(),
            ),
            googleNewsUrlResolver = unusedGoogleNewsResolver(),
            logger = testLogger,
        )

        val result = worker.parseResult("https://example.com/challenged")

        assertIs<ArticleParseResult.Challenge>(result)
        assertNull(worker.parse("https://example.com/challenged"))
    }

    @Test
    fun `a Google News link is read from the publisher page it resolves to`() = runTest {
        val requestedUrls = mutableListOf<String>()
        val worker = KleadArticleContentParser(
            contentFormat = KleadOutput.MARKDOWN,
            htmlRetriever = HtmlRetriever(
                logger = testLogger,
                client = HttpClient(MockEngine) {
                    engine {
                        addHandler { request ->
                            requestedUrls += request.url.toString()
                            respond(
                                content = articleHtml,
                                headers = headersOf(HttpHeaders.ContentType, "text/html; charset=utf-8"),
                            )
                        }
                    }
                },
                forbiddenFallbackClient = unexpectedRequestHttpClient(),
            ),
            googleNewsUrlResolver = GoogleNewsUrlResolver(
                client = HttpClient(MockEngine) {
                    engine {
                        addHandler { request ->
                            if (request.method == HttpMethod.Get) {
                                respond(GoogleNewsUrlResolverTest.INTERSTITIAL_HTML)
                            } else {
                                respond(GoogleNewsUrlResolverTest.BATCHEXECUTE_RESPONSE)
                            }
                        }
                    }
                },
                logger = testLogger,
            ),
            logger = testLogger,
        )

        val result = worker.parseResult(GOOGLE_NEWS_URL)

        val content = assertIs<ArticleParseResult.Content>(result)
        assertTrue(content.content.contains("Klead extracts article prose"), content.content)
        assertEquals(PUBLISHER_URL, content.baseUrl)
        assertEquals(listOf(PUBLISHER_URL), requestedUrls)
    }

    @Test
    fun `an unresolved Google News link fails without fetching the interstitial`() = runTest {
        val readerRequests = mutableListOf<String>()
        val readerClient = HttpClient(MockEngine) {
            engine {
                addHandler { request ->
                    readerRequests += request.url.toString()
                    respond(articleHtml, headers = headersOf(HttpHeaders.ContentType, "text/html; charset=utf-8"))
                }
            }
        }
        val worker = KleadArticleContentParser(
            contentFormat = KleadOutput.MARKDOWN,
            htmlRetriever = HtmlRetriever(
                logger = testLogger,
                client = readerClient,
                forbiddenFallbackClient = readerClient,
            ),
            googleNewsUrlResolver = GoogleNewsUrlResolver(
                client = HttpClient(MockEngine) {
                    engine { addHandler { respondError(HttpStatusCode.TooManyRequests) } }
                },
                logger = testLogger,
            ),
            logger = testLogger,
        )

        assertIs<ArticleParseResult.Failed>(worker.parseResult(GOOGLE_NEWS_URL))
        assertEquals(emptyList(), readerRequests)
    }

    @Test
    fun `parseHtml extracts the same content as a fetched page`() = runTest {
        val worker = worker(html = articleHtml)
        val url = "https://example.com/articles/klead"

        assertEquals(worker.parse(url), worker.parseHtml(articleHtml, url))
    }

    private fun challengeClient() = HttpClient(MockEngine) {
        engine {
            addHandler {
                respond(
                    content = "<html>Just a moment</html>",
                    status = HttpStatusCode.Forbidden,
                    headers = headersOf(
                        HttpHeaders.ContentType to listOf("text/html"),
                        "cf-mitigated" to listOf("challenge"),
                    ),
                )
            }
        }
    }

    private fun markdownWorker() = worker(html = "", contentFormat = KleadOutput.MARKDOWN)

    private fun worker(
        html: String,
        contentFormat: KleadOutput = KleadOutput.MARKDOWN,
    ) = KleadArticleContentParser(
        contentFormat = contentFormat,
        htmlRetriever = htmlRetriever(html),
        googleNewsUrlResolver = unusedGoogleNewsResolver(),
        logger = testLogger,
    )

    private fun unusedGoogleNewsResolver() = GoogleNewsUrlResolver(
        client = unexpectedRequestHttpClient(),
        logger = testLogger,
    )

    private fun htmlRetriever(
        html: String,
        status: HttpStatusCode = HttpStatusCode.OK,
    ): HtmlRetriever = HtmlRetriever(
        logger = testLogger,
        client = HttpClient(MockEngine) {
            engine {
                addHandler {
                    respond(
                        content = html,
                        status = status,
                        headers = headersOf(HttpHeaders.ContentType, "text/html; charset=utf-8"),
                    )
                }
            }
        },
        forbiddenFallbackClient = unexpectedRequestHttpClient(),
    )

    private fun redditPostHtml(body: String = "", media: String = "") = """
        <html><body>
          <shreddit-post post-title="Puzzle map" author="someone">
            $media
            <div slot="text-body"><div property="schema:articleBody">$body</div></div>
          </shreddit-post>
        </body></html>
    """.trimIndent()

    private companion object {
        private const val PUBLISHER_URL = "https://www.bbc.co.uk/news/articles/cdrvy3pn3r0o"
        private const val GOOGLE_NEWS_URL =
            "https://news.google.com/rss/articles/${GoogleNewsUrlResolverTest.ARTICLE_ID}?oc=5"
        private const val REDDIT_POST_URL = "https://www.reddit.com/r/MinecraftUnlimited/comments/1xb6g1l/puzzle_map/"

        private val articleBody = List(12) { index ->
            "Klead extracts article prose into clean Markdown for desktop reader mode paragraph $index."
        }.joinToString(" ")

        private val articleHtml = """
            <!doctype html>
            <html>
              <head>
                <title>Klead Reader Mode - Example Daily</title>
                <meta property="og:title" content="Klead Reader Mode">
                <meta property="og:site_name" content="Example Daily">
              </head>
              <body>
                <nav>Navigation should not appear.</nav>
                <article>
                  <h1>Klead Reader Mode</h1>
                  <p>$articleBody</p>
                  <p><strong>Markdown emphasis</strong> should survive conversion.</p>
                </article>
              </body>
            </html>
        """.trimIndent()
    }
}

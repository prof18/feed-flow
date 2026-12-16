package com.prof18.feedflow.shared.domain

import com.prof18.feedflow.core.utils.FEEDFLOW_READER_FALLBACK_USER_AGENT
import com.prof18.feedflow.core.utils.FEEDFLOW_USER_AGENT
import com.prof18.feedflow.core.utils.rejectUnsafeHosts
import com.prof18.feedflow.shared.domain.recovery.FeedChallenge
import com.prof18.feedflow.shared.test.TestDispatcherProvider.testDispatcher
import com.prof18.feedflow.shared.test.testLogger
import com.prof18.feedflow.shared.test.unexpectedRequestHttpClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.defaultRequest
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTimedValue

class HtmlRetrieverTest {

    @Test
    fun `bom takes precedence over meta charset`() = runTest(testDispatcher) {
        val checkmark = "\u2713"
        val html = """
            <html>
                <head>
                    <meta charset="iso-8859-1" />
                </head>
                <body>Check $checkmark</body>
            </html>
        """.trimIndent()
        val bytes = UTF8_BOM + html.encodeToByteArray()

        val result = retrieveHtml(bytes, contentType = "text/html")
        assertNotNull(result)
        assertTrue(result.contains(checkmark))
    }

    @Test
    fun `ilpost style page uses charset from content type header`() = runTest(testDispatcher) {
        val eAcute = '\u00E9'
        val snippet =
            "<html><head><title>Il Post</title></head>" +
                "<body>Perch$eAcute la pagina funziona</body></html>"
        val bytes = snippet.encodeToByteArray()

        val result = retrieveHtml(bytes, contentType = "text/html; charset=utf-8")
        assertNotNull(result)
        assertTrue(result.contains("Perch\u00E9"))
    }

    @Test
    fun `xml declaration charset is honored`() = runTest(testDispatcher) {
        val snippet =
            "<?xml version=\"1.0\" encoding=\"windows-1252\"?>" +
                "<html><body>\u00DCber</body></html>"
        val bytes = encodeWindows1252(snippet)

        val result = retrieveHtml(bytes)
        assertNotNull(result)
        assertTrue(result.contains("\u00DCber"))
    }

    @Test
    fun `winfuture style page uses meta charset`() = runTest(testDispatcher) {
        val snippet =
            "<html><head><meta charset=\"windows-1252\" /></head>" +
                "<body>Kampfansage an Adobe: Creator Studio startet mit H\u00FCrden</body></html>"
        val bytes = encodeWindows1252(snippet)

        val result = retrieveHtml(bytes)
        assertNotNull(result)
        assertTrue(result.contains("H\u00FCrden"))
    }

    @Test
    fun `http-equiv meta charset is honored`() = runTest(testDispatcher) {
        val snippet =
            "<html><head>" +
                "<meta http-equiv=\"content-type\" content=\"text/html; charset=iso-8859-1\" />" +
                "</head><body>Pi\u00F9 contenuti</body></html>"
        val bytes = encodeWindows1252(snippet)

        val result = retrieveHtml(bytes)
        assertNotNull(result)
        assertTrue(result.contains("Pi\u00F9"))
    }

    @Test
    fun `valid utf8 without hints defaults to utf8`() = runTest(testDispatcher) {
        val snippet = "<html><body>Euro \u20AC</body></html>"
        val bytes = snippet.encodeToByteArray()

        val result = retrieveHtml(bytes)
        assertNotNull(result)
        assertTrue(result.contains("\u20AC"))
    }

    @Test
    fun `host unsupported by http client short-circuits without hitting the engine`() = runTest(testDispatcher) {
        var requests = 0
        val retriever = HtmlRetriever(
            logger = testLogger,
            client = HttpClient(MockEngine) {
                engine {
                    addHandler {
                        requests++
                        respond(content = ByteArray(0), status = HttpStatusCode.OK)
                    }
                }
            },
            forbiddenFallbackClient = unexpectedRequestHttpClient(),
        )

        val result = retriever.retrieveHtml("https://100%example.com/feed")

        assertNull(result)
        assertEquals(0, requests)
    }

    @Test
    fun `redirect to an unsupported host never reaches the engine`() = runTest(testDispatcher) {
        val requestedHosts = mutableListOf<String>()
        val retriever = HtmlRetriever(
            logger = testLogger,
            client = HttpClient(MockEngine) {
                engine {
                    addHandler { request ->
                        requestedHosts += request.url.host
                        respond(
                            content = ByteArray(0),
                            status = HttpStatusCode.MovedPermanently,
                            headers = headersOf(HttpHeaders.Location, "https://100%zz.example/feed"),
                        )
                    }
                }
            }.rejectUnsafeHosts(),
            forbiddenFallbackClient = unexpectedRequestHttpClient(),
        )

        val result = retriever.retrieveHtml("https://example.com/feed")

        assertNull(result)
        assertEquals(listOf("example.com"), requestedHosts)
    }

    @Test
    fun `non-ascii host reaches the engine`() = runTest(testDispatcher) {
        var requests = 0
        val retriever = HtmlRetriever(
            logger = testLogger,
            client = HttpClient(MockEngine) {
                engine {
                    addHandler {
                        requests++
                        respond(content = ByteArray(0), status = HttpStatusCode.OK)
                    }
                }
            },
            forbiddenFallbackClient = unexpectedRequestHttpClient(),
        )

        retriever.retrieveHtml("https://m\u00FCnchen.example/feed")

        assertEquals(1, requests)
    }

    @Test
    fun `non-success statuses are skipped`() = runTest(testDispatcher) {
        listOf(
            HttpStatusCode.MovedPermanently,
            HttpStatusCode.NotFound,
            HttpStatusCode.InternalServerError,
        ).forEach { status ->
            val result = retrieveHtml(
                bytes = "<html><body>Error page</body></html>".encodeToByteArray(),
                status = status,
            )

            assertNull(result)
        }
    }

    @Test
    fun `forbidden html is retried once with fallback user agent`() = runTest(testDispatcher) {
        val userAgents = mutableListOf<String?>()
        var primaryRequests = 0
        var fallbackRequests = 0
        val retriever = HtmlRetriever(
            logger = testLogger,
            client = HttpClient(MockEngine) {
                defaultRequest {
                    headers.append(HttpHeaders.UserAgent, FEEDFLOW_USER_AGENT)
                }
                engine {
                    addHandler { request ->
                        primaryRequests++
                        userAgents += request.headers[HttpHeaders.UserAgent]
                        respond(ByteArray(0), HttpStatusCode.Forbidden)
                    }
                }
            },
            forbiddenFallbackClient = HttpClient(MockEngine) {
                defaultRequest {
                    headers.append(HttpHeaders.UserAgent, FEEDFLOW_READER_FALLBACK_USER_AGENT)
                }
                engine {
                    addHandler { request ->
                        fallbackRequests++
                        userAgents += request.headers[HttpHeaders.UserAgent]
                        respond(
                            content = "<html>Success</html>",
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, "text/html"),
                        )
                    }
                }
            },
        )

        assertEquals("<html>Success</html>", retriever.retrieveHtml("https://example.com"))
        assertEquals(
            listOf<String?>(FEEDFLOW_USER_AGENT, FEEDFLOW_READER_FALLBACK_USER_AGENT),
            userAgents,
        )
        assertEquals(1, primaryRequests)
        assertEquals(1, fallbackRequests)
    }

    @Test
    fun `method not allowed html is retried once with fallback user agent`() = runTest(testDispatcher) {
        var primaryRequests = 0
        var fallbackRequests = 0
        val retriever = HtmlRetriever(
            logger = testLogger,
            client = HttpClient(MockEngine) {
                engine {
                    addHandler {
                        primaryRequests++
                        // AWS WAF answers its captcha action with 405 (seen on sportskeeda.com).
                        respond(
                            content = ByteArray(0),
                            status = HttpStatusCode.MethodNotAllowed,
                            headers = headersOf("x-amzn-waf-action", "captcha"),
                        )
                    }
                }
            },
            forbiddenFallbackClient = HttpClient(MockEngine) {
                engine {
                    addHandler {
                        fallbackRequests++
                        respond(
                            content = "<html>Success</html>",
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, "text/html"),
                        )
                    }
                }
            },
        )

        assertEquals("<html>Success</html>", retriever.retrieveHtml("https://example.com"))
        assertEquals(1, primaryRequests)
        assertEquals(1, fallbackRequests)
    }

    @Test
    fun `connection failure is retried once with fallback user agent`() = runTest(testDispatcher) {
        var primaryRequests = 0
        var fallbackRequests = 0
        val retriever = HtmlRetriever(
            logger = testLogger,
            client = HttpClient(MockEngine) {
                engine {
                    addHandler {
                        primaryRequests++
                        throw IOException("HTTP/2 stream was not closed cleanly: INTERNAL_ERROR")
                    }
                }
            },
            forbiddenFallbackClient = HttpClient(MockEngine) {
                engine {
                    addHandler {
                        fallbackRequests++
                        respond(
                            content = "<html>Success</html>",
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, "text/html"),
                        )
                    }
                }
            },
        )

        assertEquals("<html>Success</html>", retriever.retrieveHtml("https://example.com"))
        assertEquals(1, primaryRequests)
        assertEquals(1, fallbackRequests)
    }

    @Test
    fun `repeated connection failure stops after two requests`() = runTest(testDispatcher) {
        var primaryRequests = 0
        var fallbackRequests = 0
        val retriever = HtmlRetriever(
            logger = testLogger,
            client = HttpClient(MockEngine) {
                engine {
                    addHandler {
                        primaryRequests++
                        throw IOException("connection reset")
                    }
                }
            },
            forbiddenFallbackClient = HttpClient(MockEngine) {
                engine {
                    addHandler {
                        fallbackRequests++
                        throw IOException("connection reset")
                    }
                }
            },
        )

        assertNull(retriever.retrieveHtml("https://example.com"))
        assertEquals(1, primaryRequests)
        assertEquals(1, fallbackRequests)
    }

    @Test
    fun `timeout is not retried with fallback user agent`() = runTest(testDispatcher) {
        var fallbackRequests = 0
        val retriever = HtmlRetriever(
            logger = testLogger,
            client = HttpClient(MockEngine) {
                engine {
                    addHandler { throw SocketTimeoutException("read timed out") }
                }
            },
            forbiddenFallbackClient = HttpClient(MockEngine) {
                engine {
                    addHandler {
                        fallbackRequests++
                        respond(content = "<html>Success</html>", status = HttpStatusCode.OK)
                    }
                }
            },
        )

        assertNull(retriever.retrieveHtml("https://example.com"))
        assertEquals(0, fallbackRequests)
    }

    @Test
    fun `non-forbidden html status is requested once`() = runTest(testDispatcher) {
        var primaryRequests = 0
        var fallbackRequests = 0
        val retriever = HtmlRetriever(
            logger = testLogger,
            client = HttpClient(MockEngine) {
                engine {
                    addHandler {
                        primaryRequests++
                        respond(content = ByteArray(0), status = HttpStatusCode.NotFound)
                    }
                }
            },
            forbiddenFallbackClient = HttpClient(MockEngine) {
                engine {
                    addHandler {
                        fallbackRequests++
                        respond(content = ByteArray(0), status = HttpStatusCode.OK)
                    }
                }
            },
        )

        assertNull(retriever.retrieveHtml("https://example.com"))
        assertEquals(1, primaryRequests)
        assertEquals(0, fallbackRequests)
    }

    @Test
    fun `repeated forbidden html stops after two requests`() = runTest(testDispatcher) {
        var primaryRequests = 0
        var fallbackRequests = 0
        val retriever = HtmlRetriever(
            logger = testLogger,
            client = HttpClient(MockEngine) {
                engine {
                    addHandler {
                        primaryRequests++
                        respond(content = ByteArray(0), status = HttpStatusCode.Forbidden)
                    }
                }
            },
            forbiddenFallbackClient = HttpClient(MockEngine) {
                engine {
                    addHandler {
                        fallbackRequests++
                        respond(content = ByteArray(0), status = HttpStatusCode.Forbidden)
                    }
                }
            },
        )

        assertNull(retriever.retrieveHtml("https://example.com"))
        assertEquals(1, primaryRequests)
        assertEquals(1, fallbackRequests)
    }

    @Test
    fun `non-readable content types are skipped`() = runTest(testDispatcher) {
        listOf(
            "audio/mpeg",
            "video/mp4",
            "image/jpeg",
            "application/pdf",
            "application/octet-stream",
        ).forEach { contentType ->
            val result = retrieveHtml(
                bytes = "<html><body>Not really read</body></html>".encodeToByteArray(),
                contentType = contentType,
            )

            assertNull(result)
        }
    }

    @Test
    fun `readable content types are accepted`() = runTest(testDispatcher) {
        listOf(
            "text/html; charset=utf-8",
            "application/xhtml+xml",
            "application/xml",
            "text/xml",
            "application/rss+xml",
            "application/atom+xml",
        ).forEach { contentType ->
            val result = retrieveHtml(
                bytes = "<html><body>Readable</body></html>".encodeToByteArray(),
                contentType = contentType,
            )

            assertNotNull(result)
        }
    }

    @Test
    fun `request sends readable content accept header`() = runTest(testDispatcher) {
        var acceptHeader: String? = null
        val retriever = HtmlRetriever(
            logger = testLogger,
            client = HttpClient(MockEngine) {
                engine {
                    addHandler { request ->
                        acceptHeader = request.headers[HttpHeaders.Accept]
                        respond(
                            content = "<html><body>Readable</body></html>".encodeToByteArray(),
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, "text/html"),
                        )
                    }
                }
            },
            forbiddenFallbackClient = unexpectedRequestHttpClient(),
        )

        val result = retriever.retrieveHtml("https://example.com")

        assertNotNull(result)
        assertNotNull(acceptHeader)
        assertTrue(requireNotNull(acceptHeader).contains("text/html"))
        assertFalse(requireNotNull(acceptHeader).contains("audio/"))
    }

    @Test
    fun `oversized response via content-length header is skipped`() = runTest(testDispatcher) {
        val retriever = HtmlRetriever(
            logger = testLogger,
            client = HttpClient(MockEngine) {
                engine {
                    addHandler {
                        respond(
                            content = ByteArray(100),
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentLength, "${6 * 1024 * 1024}"),
                        )
                    }
                }
            },
            forbiddenFallbackClient = unexpectedRequestHttpClient(),
        )
        val result = retriever.retrieveHtml("https://example.com")
        assertNull(result)
    }

    @Test
    fun `oversized response body without content-length is skipped`() = runTest(testDispatcher) {
        val oversizedBody = ByteArray(5 * 1024 * 1024 + 1)
        val result = retrieveHtml(oversizedBody)
        assertNull(result)
    }

    @Test
    fun `large body within cap still sniffs charset from head`() = runTest(testDispatcher) {
        val metaHead = encodeWindows1252(
            "<html><head><meta charset=\"windows-1252\" /></head><body>Hürden",
        )
        val padding = ByteArray(50 * 1024) { 'A'.code.toByte() }
        val bytes = metaHead + padding
        val result = retrieveHtml(bytes)
        assertNotNull(result)
        assertTrue(result.contains("Hürden"))
    }

    @Test
    fun `invalid utf8 without hints defaults to iso-8859-1`() = runTest(testDispatcher) {
        val prefix = "<html><body>".encodeToByteArray()
        val suffix = "</body></html>".encodeToByteArray()
        val bytes = prefix + byteArrayOf(0xE4.toByte()) + suffix

        val result = retrieveHtml(bytes)
        assertNotNull(result)
        assertTrue(result.contains("\u00E4"))
    }

    @Test
    fun `challenge on primary and fallback returns a challenge result`() = runTest(testDispatcher) {
        val retriever = HtmlRetriever(
            logger = testLogger,
            client = challengeClient(),
            forbiddenFallbackClient = challengeClient(),
        )

        assertEquals(
            HtmlRetrievalResult.Challenge(
                FeedChallenge(
                    requestedUrl = ARTICLE_URL,
                    effectiveUrl = ARTICLE_URL,
                    statusCode = 403,
                    retryAfter = null,
                ),
            ),
            retriever.retrieveResult(ARTICLE_URL),
        )
        assertNull(retriever.retrieveHtml(ARTICLE_URL))
    }

    @Test
    fun `challenge on primary with fallback content returns content`() = runTest(testDispatcher) {
        val retriever = HtmlRetriever(
            logger = testLogger,
            client = challengeClient(),
            forbiddenFallbackClient = htmlClient("<html>Fallback</html>"),
        )

        assertEquals(
            HtmlRetrievalResult.Content(html = "<html>Fallback</html>", effectiveUrl = ARTICLE_URL),
            retriever.retrieveResult(ARTICLE_URL),
        )
    }

    @Test
    fun `normal content is still returned by retrieveHtml`() = runTest(testDispatcher) {
        val retriever = HtmlRetriever(
            logger = testLogger,
            client = htmlClient("<html>Normal</html>"),
            forbiddenFallbackClient = unexpectedRequestHttpClient(),
        )

        assertEquals("<html>Normal</html>", retriever.retrieveHtml(ARTICLE_URL))
    }

    @Test
    fun `decodeCaptured rejects unreadable oversized or unsafe captures`() {
        val retriever = HtmlRetriever(
            logger = testLogger,
            client = unexpectedRequestHttpClient(),
            forbiddenFallbackClient = unexpectedRequestHttpClient(),
        )
        val html = "<html>Captured</html>".encodeToByteArray()

        assertEquals(
            HtmlRetrievalResult.Failed,
            retriever.decodeCaptured(html, "application/pdf", ARTICLE_URL),
        )
        assertEquals(
            HtmlRetrievalResult.Failed,
            retriever.decodeCaptured(ByteArray(5 * 1024 * 1024 + 1), "text/html", ARTICLE_URL),
        )
        assertEquals(
            HtmlRetrievalResult.Failed,
            retriever.decodeCaptured(html, "text/html", "https://bad%host/article"),
        )
        assertEquals(
            HtmlRetrievalResult.Content("<html>Captured</html>", ARTICLE_URL),
            retriever.decodeCaptured(html, "text/html; charset=utf-8", ARTICLE_URL),
        )
    }

    @Test
    fun `an image host that never answers is given up on after five seconds`() = runTest(testDispatcher) {
        val retriever = HtmlRetriever(
            logger = testLogger,
            client = HttpClient(MockEngine) {
                install(HttpTimeout) { requestTimeoutMillis = 30_000 }
                engine {
                    dispatcher = testDispatcher
                    addHandler { awaitCancellation() }
                }
            },
            forbiddenFallbackClient = unexpectedRequestHttpClient(),
        )

        val (isAvailable, elapsed) = testScheduler.timeSource.measureTimedValue {
            retriever.isUrlAvailable("https://example.com/favicon.ico")
        }

        assertTrue(isAvailable)
        assertEquals(5.seconds, elapsed)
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

    private fun htmlClient(html: String) = HttpClient(MockEngine) {
        engine {
            addHandler {
                respond(
                    content = html,
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "text/html"),
                )
            }
        }
    }

    private companion object {
        private val UTF8_BOM = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        private const val ARTICLE_URL = "https://example.com/article"
    }

    private fun encodeWindows1252(text: String): ByteArray {
        val bytes = ByteArray(text.length)
        text.forEachIndexed { index, char ->
            bytes[index] = when {
                char.code <= 0x7F -> char.code.toByte()
                char.code <= 0xFF -> char.code.toByte()
                else -> '?'.code.toByte()
            }
        }
        return bytes
    }

    private suspend fun retrieveHtml(
        bytes: ByteArray,
        contentType: String? = null,
        status: HttpStatusCode = HttpStatusCode.OK,
    ): String? {
        val headers = Headers.build {
            if (contentType != null) append(HttpHeaders.ContentType, contentType)
        }
        val retriever = HtmlRetriever(
            logger = testLogger,
            client = HttpClient(MockEngine) {
                engine {
                    addHandler {
                        respond(
                            content = bytes,
                            status = status,
                            headers = headers,
                        )
                    }
                }
            },
            forbiddenFallbackClient = unexpectedRequestHttpClient(),
        )
        return retriever.retrieveHtml("https://example.com")
    }
}

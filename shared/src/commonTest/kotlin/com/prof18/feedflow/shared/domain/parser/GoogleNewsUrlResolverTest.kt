package com.prof18.feedflow.shared.domain.parser

import com.prof18.feedflow.shared.test.testLogger
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import io.ktor.http.parseQueryString
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GoogleNewsUrlResolverTest {

    @Test
    fun `recognizes Google News article redirect links`() {
        assertTrue(GoogleNewsUrlResolver.isRedirect("https://news.google.com/rss/articles/$ARTICLE_ID?oc=5"))
        assertTrue(GoogleNewsUrlResolver.isRedirect("https://news.google.com/articles/$ARTICLE_ID"))
        assertFalse(GoogleNewsUrlResolver.isRedirect("https://news.google.com/home?hl=en-US"))
        assertFalse(GoogleNewsUrlResolver.isRedirect("https://news.google.com/rss/articles/"))
        assertFalse(GoogleNewsUrlResolver.isRedirect("https://example.com/rss/articles/$ARTICLE_ID"))
        assertFalse(GoogleNewsUrlResolver.isRedirect("not a url"))
    }

    @Test
    fun `resolves the publisher URL through the interstitial tokens`() = runTest {
        val requests = mutableListOf<HttpRequestData>()
        val resolver = resolver { request ->
            requests += request
            when (request.method) {
                HttpMethod.Get -> respondHtml(INTERSTITIAL_HTML)
                else -> respond(BATCHEXECUTE_RESPONSE)
            }
        }

        val resolved = resolver.resolve("https://news.google.com/rss/articles/$ARTICLE_ID?oc=5")

        assertEquals("https://www.bbc.co.uk/news/articles/cdrvy3pn3r0o", resolved)
        val (page, rpc) = requests
        assertEquals("https://news.google.com/rss/articles/$ARTICLE_ID?oc=5", page.url.toString())
        assertEquals("CONSENT=YES+", page.headers[HttpHeaders.Cookie])
        assertEquals("https://news.google.com/_/DotsSplashUi/data/batchexecute", rpc.url.toString())
        val form = parseQueryString((rpc.body as OutgoingContent.ByteArrayContent).bytes().decodeToString())
        val fReq = form["f.req"].orEmpty()
        assertTrue(fReq.startsWith("""[[["Fbv4je","""), fReq)
        assertTrue(fReq.contains("""\"$ARTICLE_ID\",$TIMESTAMP,\"$SIGNATURE\""""), fReq)
    }

    @Test
    fun `returns null when the page carries no tokens`() = runTest {
        val resolver = resolver { respondHtml("<html><body>Before you continue to Google</body></html>") }

        assertNull(resolver.resolve("https://news.google.com/rss/articles/$ARTICLE_ID"))
    }

    @Test
    fun `returns null when Google rate limits the page`() = runTest {
        val resolver = resolver { respondError(HttpStatusCode.TooManyRequests) }

        assertNull(resolver.resolve("https://news.google.com/rss/articles/$ARTICLE_ID"))
    }

    @Test
    fun `returns null when the RPC fails`() = runTest {
        val resolver = resolver { request ->
            when (request.method) {
                HttpMethod.Get -> respondHtml(INTERSTITIAL_HTML)
                else -> respondError(HttpStatusCode.InternalServerError)
            }
        }

        assertNull(resolver.resolve("https://news.google.com/rss/articles/$ARTICLE_ID"))
    }

    @Test
    fun `returns null when the RPC answer has no publisher URL`() = runTest {
        val resolver = resolver { request ->
            when (request.method) {
                HttpMethod.Get -> respondHtml(INTERSTITIAL_HTML)
                else -> respond(""")]}'""" + "\n\n" + """[["er",null,null,null,null,400,null,null,null,3]]""")
            }
        }

        assertNull(resolver.resolve("https://news.google.com/rss/articles/$ARTICLE_ID"))
    }

    @Test
    fun `does not resolve back to Google News`() = runTest {
        val resolver = resolver { request ->
            when (request.method) {
                HttpMethod.Get -> respondHtml(INTERSTITIAL_HTML)
                else -> respond(
                    BATCHEXECUTE_RESPONSE.replace(
                        "https://www.bbc.co.uk/news/articles/cdrvy3pn3r0o",
                        "https://news.google.com/rss/articles/$ARTICLE_ID",
                    ),
                )
            }
        }

        assertNull(resolver.resolve("https://news.google.com/rss/articles/$ARTICLE_ID"))
    }

    private fun resolver(
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ) = GoogleNewsUrlResolver(
        client = HttpClient(MockEngine) { engine { addHandler(handler) } },
        logger = testLogger,
    )

    private fun MockRequestHandleScope.respondHtml(html: String) = respond(
        content = html,
        headers = headersOf(HttpHeaders.ContentType, "text/html; charset=utf-8"),
    )

    internal companion object {
        const val ARTICLE_ID =
            "CBMiXEFVX3lxTE1sRC1FM3dKdm16Z3picUs3T3pHR2xWbUpLVmV1bXpUR3VFRkw1czFycndyOUgzQnZOMC04eFV5VnhFRG04NVpTdEtP" +
                "LXpfbF9pcFM1dERYRHNHS0VC"
        const val SIGNATURE = "AcrgZTCMh07VaMnZShoF_x-Q3sKp9vLm"
        const val TIMESTAMP = "1796795919"

        // The interstitial news.google.com serves for an article link, reduced to the element
        // that carries the tokens: the rest of the 600 KB page is scripts the resolver never reads.
        val INTERSTITIAL_HTML = """
            <!doctype html><html lang="en-US"><head><title>Google News</title></head><body>
            <c-wiz data-n-a-id="$ARTICLE_ID" data-n-a-ts="$TIMESTAMP" data-n-a-sg="$SIGNATURE"></c-wiz>
            </body></html>
        """.trimIndent()

        // Captured from news.google.com/_/DotsSplashUi/data/batchexecute on 2026-12-09.
        const val BATCHEXECUTE_RESPONSE = """)]}'""" + "\n\n" +
            """[["wrb.fr","Fbv4je","[\"garturlres\",\"https://www.bbc.co.uk/news/articles/cdrvy3pn3r0o\",1]",""" +
            """null,null,null,"generic"],["di",12],["af.httprm",11,"-2263506674569810053",27]]"""
    }
}

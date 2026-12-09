package com.prof18.feedflow.shared.domain.parser

import co.touchlab.kermit.Logger
import com.prof18.feedflow.core.utils.HttpHostValidator
import io.ktor.client.HttpClient
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.Url
import io.ktor.http.isSuccess
import io.ktor.http.parameters
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/**
 * Google News feeds link to `news.google.com/rss/articles/<id>`, which serves a JavaScript page instead of
 * the article. The page carries a signature and a timestamp; Google's own `batchexecute` RPC trades them
 * for the publisher URL. This is an undocumented API, so every failure returns null and the reader falls
 * back to showing the page in a web view, which follows the redirect itself.
 */
internal class GoogleNewsUrlResolver(
    private val client: HttpClient,
    private val logger: Logger,
) {

    suspend fun resolve(url: String): String? = try {
        val articleId = articleId(url) ?: return null
        val page = client.get(url) { header(HttpHeaders.Cookie, CONSENT_COOKIE) }.successText()
        val signature = page?.let { SIGNATURE_REGEX.find(it) }?.groupValues?.get(1)
        val timestamp = page?.let { TIMESTAMP_REGEX.find(it) }?.groupValues?.get(1)
        if (signature == null || timestamp == null) {
            logger.d { "Google News page has no redirect tokens: $url" }
            null
        } else {
            val response = client.submitForm(
                url = BATCHEXECUTE_URL,
                formParameters = parameters { append("f.req", request(articleId, timestamp, signature)) },
            ).successText()
            response?.let(::publisherUrl).also { resolved ->
                logger.d { "Google News link resolved to $resolved: $url" }
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        logger.d(e) { "Unable to resolve Google News link: $url" }
        null
    }

    private suspend fun HttpResponse.successText(): String? = if (status.isSuccess()) bodyAsText() else null

    private fun request(articleId: String, timestamp: String, signature: String): String {
        val payload = """["garturlreq",$CLIENT_CONTEXT,"$articleId",$timestamp,"$signature"]"""
        val call = JsonArray(listOf(JsonPrimitive(RPC_ID), JsonPrimitive(payload), JsonNull, JsonPrimitive("generic")))
        return JsonArray(listOf(JsonArray(listOf(call)))).toString()
    }

    /** The answer is `)]}'` followed by a JSON array whose RPC entry holds `["garturlres","<url>",1]` as a string. */
    private fun publisherUrl(response: String): String? {
        val envelope = Json.parseToJsonElement(response.substringAfter(RESPONSE_PREFIX)).jsonArray
        val result = envelope
            .map { it.jsonArray }
            .firstOrNull { it.getOrNull(1)?.jsonPrimitive?.contentOrNull == RPC_ID }
            ?.getOrNull(2)?.jsonPrimitive?.contentOrNull
            ?: return null
        val url = Json.parseToJsonElement(result).jsonArray
            .takeIf { it.firstOrNull()?.jsonPrimitive?.contentOrNull == "garturlres" }
            ?.getOrNull(1)?.jsonPrimitive?.contentOrNull
        return url?.takeIf { (it.startsWith("https://") || it.startsWith("http://")) && !isRedirect(it) }
            ?.takeIf { HttpHostValidator.isUrlSafeForHttpClient(it) }
    }

    companion object {
        fun isRedirect(url: String): Boolean = articleId(url) != null

        private fun articleId(url: String): String? {
            val parsed = runCatching { Url(url) }.getOrNull() ?: return null
            if (parsed.host != GOOGLE_NEWS_HOST) return null
            val segments = parsed.segments
            val articlesIndex = segments.indexOf("articles")
            val isArticlePath = segments.size == articlesIndex + 2 &&
                (articlesIndex == 0 || (articlesIndex == 1 && segments[0] == "rss"))
            return segments.lastOrNull()?.takeIf { isArticlePath && ARTICLE_ID_REGEX.matches(it) }
        }

        private const val GOOGLE_NEWS_HOST = "news.google.com"
        private const val BATCHEXECUTE_URL = "https://news.google.com/_/DotsSplashUi/data/batchexecute"
        private const val CONSENT_COOKIE = "CONSENT=YES+"
        private const val RPC_ID = "Fbv4je"
        private const val RESPONSE_PREFIX = ")]}'"
        private const val CLIENT_CONTEXT = """[["X","X",["X","X"],null,null,1,1,"US:en",null,1,null,null,null,null,""" +
            """null,0,1],"X","X",1,[1,1,1],1,1,null,0,0,null,0]"""
        private val ARTICLE_ID_REGEX = Regex("[A-Za-z0-9_-]+")
        private val SIGNATURE_REGEX = Regex("""data-n-a-sg="([A-Za-z0-9_-]+)"""")
        private val TIMESTAMP_REGEX = Regex("""data-n-a-ts="(\d+)"""")
    }
}

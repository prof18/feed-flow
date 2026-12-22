package com.prof18.feedflow.feedsync.test.greader

import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.feedsync.test.createMockHttpClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.forms.FormDataContent
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * A Google Reader server that keeps its articles in memory and behaves like [provider]: it pages ID
 * lists, filters by stream and applies tag edits. Use it when a test needs more than fixed responses.
 */
class FakeGReaderServer(var provider: SyncAccounts = SyncAccounts.FRESH_RSS) {

    data class Article(
        val id: Long,
        val feedId: String = DEFAULT_FEED_ID,
        val publishedSeconds: Long = DEFAULT_TIME_SECONDS,
        val crawledSeconds: Long = publishedSeconds,
        val isRead: Boolean = false,
        val isStarred: Boolean = false,
        val isUsable: Boolean = true,
    ) {
        /** The id FeedFlow stores. */
        val hexId: String = id.toULong().toString(HEX_RADIX).padStart(HEX_ID_LENGTH, '0')
    }

    data class Request(val path: String, val parameters: Parameters) {
        val stream: String get() = parameters["s"].orEmpty()
        val itemIds: List<String> get() = parameters.getAll("i").orEmpty()
    }

    var articles: List<Article> = emptyList()
    var feedIds: List<String> = listOf(DEFAULT_FEED_ID)

    /** The most articles or IDs one answer holds. Null for the provider's own limit. */
    var maxPageSize: Int? = null

    val requests: List<Request> get() = recordedRequests
    private val recordedRequests = mutableListOf<Request>()

    /** Answers with a server error every request this returns true for. */
    var isFailing: (Request) -> Boolean = { false }

    /** Content requests that get an answer without articles, as FreshRSS sends when its database fails. */
    var isAnsweredEmpty: (Request) -> Boolean = { false }

    /** Articles the server lists but leaves out of its content answers, as a FreshRSS extension can do. */
    var idsWithoutContent: Set<Long> = emptySet()

    /** Runs when a request arrives, before the server acts on it. */
    var beforeAnswer: suspend (Request) -> Unit = {}

    /** Runs after the answer is built and before it is delivered, so the answer can become outdated. */
    var beforeDelivery: suspend (Request) -> Unit = {}

    fun idListRequests(): List<Request> = requests.filter { it.path == ITEM_IDS_PATH }

    /** The hex ids of every article whose content was requested, one entry per request. */
    fun requestedContentIds(): List<String> = requests
        .filter { it.path == ITEM_CONTENTS_PATH }
        .flatMap { it.itemIds }
        .map { it.removePrefix(ITEM_ID_PREFIX) }

    internal fun createEngine(dispatcher: CoroutineDispatcher): MockEngine {
        val config = MockEngineConfig()
        config.dispatcher = dispatcher
        config.addHandler { data ->
            val request = data.toRequest()
            recordedRequests.add(request)
            beforeAnswer(request)
            val answer = if (isFailing(request)) null else answer(request)
            beforeDelivery(request)
            if (answer == null) {
                respond(content = "Error", status = HttpStatusCode.InternalServerError)
            } else {
                respond(
                    content = answer,
                    headers = headersOf(HttpHeaders.ContentType, request.answerType()),
                )
            }
        }
        return MockEngine(config)
    }

    private fun HttpRequestData.toRequest() = Request(
        path = url.encodedPath.substringAfter("/reader/api/0"),
        parameters = (body as? FormDataContent)?.formData ?: url.parameters,
    )

    private fun Request.answerType() =
        if (path == "/token" || path.endsWith(LOGIN_PATH)) "text/plain" else "application/json"

    private fun answer(request: Request): String = when {
        request.path.endsWith(LOGIN_PATH) -> "SID=test\nLSID=null\nAuth=testuser/token"
        request.path == "/token" -> "test-token"
        request.path == "/subscription/list" -> subscriptions()
        request.path == ITEM_IDS_PATH -> itemIds(request.parameters)
        request.path == ITEM_CONTENTS_PATH && isAnsweredEmpty(request) -> itemContents(emptyList())
        request.path == ITEM_CONTENTS_PATH -> itemContents(request.itemIds)
        request.path.startsWith(STREAM_CONTENTS_PATH) -> streamContents(request)
        request.path == "/edit-tag" -> editTag(request)
        else -> error("FakeGReaderServer does not know ${request.path}")
    }

    private fun subscriptions(): String = buildJsonObject {
        putJsonArray("subscriptions") {
            feedIds.forEach { feedId ->
                addJsonObject {
                    put("id", feedId)
                    put("title", feedId)
                    put("url", "https://example.com/$feedId.xml")
                    put("htmlUrl", "https://example.com/$feedId")
                    putJsonArray("categories") {}
                }
            }
        }
    }.toString()

    private fun itemIds(parameters: Parameters): String {
        val matching = select(parameters["s"].orEmpty(), parameters)
        val (page, continuation) = matching.page(parameters)
        return buildJsonObject {
            putJsonArray("itemRefs") {
                page.forEach { article -> addJsonObject { put("id", article.id.toString()) } }
            }
            put("continuation", continuation)
        }.toString()
    }

    private fun streamContents(request: Request): String {
        val matching = select(request.path.substringAfter("$STREAM_CONTENTS_PATH/"), request.parameters)
        val (page, continuation) = matching.page(request.parameters)
        return buildJsonObject {
            putJsonArray("items") { page.forEach { add(it.toJson()) } }
            put("continuation", continuation)
        }.toString()
    }

    private fun itemContents(itemIds: List<String>): String {
        val requestedIds = itemIds.mapTo(mutableSetOf(), ::parseItemId)
        return buildJsonObject {
            putJsonArray("items") {
                articles.filter { it.id in requestedIds && it.id !in idsWithoutContent }.forEach { add(it.toJson()) }
            }
        }.toString()
    }

    private fun editTag(request: Request): String {
        val editedIds = request.itemIds.mapTo(mutableSetOf(), ::parseItemId)
        val added = request.parameters["a"]
        val removed = request.parameters["r"]
        articles = articles.map { article ->
            when {
                article.id !in editedIds -> article
                added == READ -> article.copy(isRead = true)
                removed == READ -> article.copy(isRead = false)
                added == STARRED -> article.copy(isStarred = true)
                removed == STARRED -> article.copy(isStarred = false)
                else -> article
            }
        }
        return "OK"
    }

    private fun select(stream: String, parameters: Parameters): List<Article> {
        val excluded = parameters.getAll("xt").orEmpty()
            // FreshRSS reads a single value, and PHP keeps the last one.
            .let { if (provider == SyncAccounts.FRESH_RSS) it.takeLast(1) else it }
        val olderThan = parameters["ot"]?.toLong() ?: 0
        return articles
            .filter { stream != STARRED || it.isStarred }
            .filterNot { READ in excluded && it.isRead }
            .filterNot { STARRED in excluded && it.isStarred }
            .filter {
                // Miniflux compares with the publish date, the others with the arrival time.
                val time = if (provider == SyncAccounts.MINIFLUX) it.publishedSeconds else it.crawledSeconds
                time >= olderThan
            }
            .sortedByDescending { it.id }
    }

    private fun List<Article>.page(parameters: Parameters): Pair<List<Article>, String?> {
        val offset = parameters["c"]?.toInt() ?: 0
        val pageLimit = maxPageSize ?: if (provider == SyncAccounts.BAZQUX) BAZQUX_PAGE_LIMIT else PAGE_LIMIT
        val pageSize = minOf(parameters["n"]?.toInt() ?: DEFAULT_PAGE_SIZE, pageLimit)
        val page = drop(offset).take(pageSize)
        val next = offset + page.size
        // FreshRSS cannot tell a full last page from one with more behind it.
        val hasMore = next < size || (provider == SyncAccounts.FRESH_RSS && page.size == pageSize)
        return page to next.toString().takeIf { hasMore }
    }

    private fun parseItemId(itemId: String): Long {
        if (provider == SyncAccounts.BAZQUX) {
            require(itemId.startsWith(ITEM_ID_PREFIX)) { "BazQux needs the long item id, got $itemId" }
        }
        return itemId.removePrefix(ITEM_ID_PREFIX).toULong(HEX_RADIX).toLong()
    }

    private fun Article.toJson(): JsonObject = buildJsonObject {
        put("id", "$ITEM_ID_PREFIX$hexId")
        put("published", publishedSeconds)
        put("crawlTimeMsec", (crawledSeconds * MILLIS_IN_SECOND).toString())
        put("title", "Article $id")
        if (isUsable) {
            putJsonArray("canonical") { addJsonObject { put("href", "https://example.com/$hexId") } }
            putJsonObject("summary") { put("content", "Summary $id") }
        }
        putJsonObject("origin") {
            put("streamId", feedId)
            put("title", feedId)
            put("htmlUrl", "https://example.com/$feedId")
        }
        putJsonArray("categories") {
            add(JsonPrimitive(READING_LIST))
            if (isRead) add(JsonPrimitive(READ))
            if (isStarred) add(JsonPrimitive(STARRED))
        }
    }

    companion object {
        const val DEFAULT_FEED_ID = "feed/1"
        const val DEFAULT_TIME_SECONDS = 1_700_000_000L
        const val READING_LIST = "user/-/state/com.google/reading-list"
        const val READ = "user/-/state/com.google/read"
        const val STARRED = "user/-/state/com.google/starred"

        private const val LOGIN_PATH = "/accounts/ClientLogin"
        private const val ITEM_IDS_PATH = "/stream/items/ids"
        private const val ITEM_CONTENTS_PATH = "/stream/items/contents"
        private const val STREAM_CONTENTS_PATH = "/stream/contents"
        private const val ITEM_ID_PREFIX = "tag:google.com,2005:reader/item/"
        private const val PAGE_LIMIT = 10_000
        private const val BAZQUX_PAGE_LIMIT = 50_000
        private const val DEFAULT_PAGE_SIZE = 20
        private const val HEX_RADIX = 16
        private const val HEX_ID_LENGTH = 16
        private const val MILLIS_IN_SECOND = 1_000
    }
}

fun createFakeGReaderHttpClient(
    server: FakeGReaderServer,
    baseURL: String,
    dispatcher: CoroutineDispatcher,
): HttpClient = createMockHttpClient(server.createEngine(dispatcher), baseURL)

package com.prof18.feedflow.shared.domain.feed

import app.cash.turbine.test
import com.prof18.feedflow.core.model.ArticleOpenMode
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedItem
import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.model.FeedOrder
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.FeedSyncError
import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.feedsync.greader.di.getGReaderTestModule
import com.prof18.feedflow.feedsync.greader.domain.GReaderRepository
import com.prof18.feedflow.feedsync.networkcore.NetworkSettings
import com.prof18.feedflow.feedsync.test.greader.FakeGReaderServer
import com.prof18.feedflow.feedsync.test.greader.FakeGReaderServer.Article
import com.prof18.feedflow.feedsync.test.greader.createFakeGReaderHttpClient
import com.prof18.feedflow.shared.presentation.model.SyncError
import com.prof18.feedflow.shared.test.toParsedFeedSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.koin.core.module.Module
import org.koin.test.inject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock

class FeedFetcherRepositoryGReaderSyncTest : FeedFetcherRepositoryTestBase() {

    private val feedFetcherRepository: FeedFetcherRepository by inject()
    private val feedActionsRepository: FeedActionsRepository by inject()
    private val feedStateRepository: FeedStateRepository by inject()
    private val gReaderRepository: GReaderRepository by inject()
    private val databaseHelper: DatabaseHelper by inject()
    private val settings: NetworkSettings by inject()

    private lateinit var server: FakeGReaderServer

    override fun getTestModules(): List<Module> {
        server = FakeGReaderServer()
        return super.getTestModules() +
            getGReaderTestModule(createFakeGReaderHttpClient(server, SERVER_URL, testDispatcher))
    }

    @Test
    fun `articles past the first thousand get the state the server lists over several pages`() =
        runTest(testDispatcher) {
            setupAccount()
            server.maxPageSize = 500
            val listed = (1L..1_200L).map { Article(id = it, isStarred = true) }
            val readElsewhere = Article(id = 1_201, isRead = true)
            server.articles = listed + readElsewhere
            store(listed.map { it.copy(isRead = it.id % 2 == 0L, isStarred = it.id % 2 == 0L) })
            store(listOf(readElsewhere.copy(isRead = false, isStarred = true)))

            sync()

            val states = states()
            assertEquals(1_201, states.size)
            assertEquals(State(isRead = true, isBookmarked = false), states[readElsewhere.hexId])
            assertEquals(
                setOf(readElsewhere.hexId),
                states.filterValues { it != State(isRead = false, isBookmarked = true) }.keys,
            )
        }

    @Test
    fun `an unread article past the list limit is not marked as read`() = runTest(testDispatcher) {
        setupAccount()
        server.articles = (1L..10_001L).map { Article(id = it) }
        store(server.articles)

        sync()

        assertEquals(emptySet(), states().filterValues { it.isRead }.keys)
    }

    @Test
    fun `a successful sync moves the last sync date forward`() = runTest(testDispatcher) {
        setupAccount(lastSyncDate = 1_600_000_000)
        val before = Clock.System.now().epochSeconds

        sync()

        val lastSyncDate = settings.getLastSyncDate() ?: 0
        assertTrue(lastSyncDate >= before, "Expected at least $before, got $lastSyncDate")
    }

    @Test
    fun `a failed unread list reports an error and keeps the last sync date`() = runTest(testDispatcher) {
        setupAccount(lastSyncDate = 1_600_000_000)
        server.isFailing = { it.path == "/stream/items/ids" && it.stream == FakeGReaderServer.READING_LIST }

        feedStateRepository.errorState.test {
            sync()

            assertEquals(FeedSyncError.SyncFeedsFailed, assertIs<SyncError>(awaitItem()).errorCode)
        }
        assertEquals(1_600_000_000, settings.getLastSyncDate())
    }

    @Test
    fun `a read and a bookmark made while the lists are on their way survive the sync`() = runTest(testDispatcher) {
        setupAccount()
        val (read, bookmarked) = listOf(Article(id = 1), Article(id = 2))
        server.articles = listOf(read, bookmarked)
        store(server.articles)
        var isEdited = false
        server.beforeDelivery = { request ->
            if (request.path == "/stream/items/ids" && !isEdited) {
                isEdited = true
                feedActionsRepository.markAsRead(hashSetOf(FeedItemId(read.hexId)))
                feedActionsRepository.updateBookmarkStatus(FeedItemId(bookmarked.hexId), isBookmarked = true)
            }
        }

        sync()

        assertEquals(
            mapOf(
                read.hexId to State(isRead = true, isBookmarked = false),
                bookmarked.hexId to State(isRead = false, isBookmarked = true),
            ),
            states(),
        )
    }

    @Test
    fun `a bookmark on its way to the server survives the syncs around it`() = runTest(testDispatcher) {
        setupAccount()
        val article = Article(id = 1)
        server.articles = listOf(article)
        store(server.articles)
        val isSecondListBuilt = CompletableDeferred<Unit>()
        val isBookmarkSent = CompletableDeferred<Unit>()
        server.beforeAnswer = { if (it.path == "/edit-tag") isSecondListBuilt.await() }
        launch {
            feedActionsRepository.updateBookmarkStatus(FeedItemId(article.hexId), isBookmarked = true)
            isBookmarkSent.complete(Unit)
        }
        runCurrent()

        sync()
        server.beforeDelivery = { request ->
            if (request.stream == FakeGReaderServer.STARRED) {
                isSecondListBuilt.complete(Unit)
                isBookmarkSent.await()
            }
        }
        sync()

        assertEquals(mapOf(article.hexId to State(isRead = false, isBookmarked = true)), states())
    }

    @Test
    fun `disconnecting during a sync leaves nothing of the old account`() = runTest(testDispatcher) {
        setupAccount()
        server.articles = listOf(Article(id = 1))
        var disconnection: Job? = null
        server.beforeDelivery = { request ->
            if (request.path == "/stream/items/ids" && disconnection == null) {
                disconnection = launch { gReaderRepository.disconnect() }
                yield()
            }
        }

        sync()

        assertTrue(disconnection?.isCompleted == true)
        assertEquals(emptyMap(), states())
        assertNull(settings.getLastSyncDate())
    }

    @Test
    fun `articles read elsewhere are downloaded only when they are bookmarked`() = runTest(testDispatcher) {
        setupAccount()
        val unread = Article(id = 1)
        val readAndBookmarked = Article(id = 2, isRead = true, isStarred = true)
        server.articles = listOf(unread, readAndBookmarked, Article(id = 3, isRead = true))

        sync()

        assertEquals(
            mapOf(
                unread.hexId to State(isRead = false, isBookmarked = false),
                readAndBookmarked.hexId to State(isRead = true, isBookmarked = true),
            ),
            states(),
        )
    }

    @Test
    fun `a failed download keeps what was saved and the next sync fetches only the rest`() = runTest(testDispatcher) {
        setupAccount()
        server.articles = (1L..250L).map { Article(id = it) }
        val oldest = server.articles.take(50).map { it.hexId }.toSet()
        server.isFailing = { it.path == ITEM_CONTENTS && server.requestedContentIds().size > 200 }

        feedStateRepository.errorState.test {
            sync()

            assertEquals(FeedSyncError.SyncFeedsFailed, assertIs<SyncError>(awaitItem()).errorCode)
        }
        assertEquals(server.articles.map { it.hexId }.toSet() - oldest, states().keys)

        server.isFailing = { false }
        val requestedBefore = server.requestedContentIds().size
        sync()

        assertEquals(oldest, server.requestedContentIds().drop(requestedBefore).toSet())
        assertEquals(250, states().size)
    }

    @Test
    fun `a large backlog arrives over several syncs with the newest articles first`() = runTest(testDispatcher) {
        setupAccount()
        server.articles = (1L..1_500L).map { Article(id = it) }

        sync()
        assertEquals(server.articles.takeLast(1_000).map { it.hexId }.toSet(), states().keys)

        sync()
        assertEquals(1_500, states().size)
    }

    @Test
    fun `an article without a link or text is requested once`() = runTest(testDispatcher) {
        setupAccount()
        val unusable = Article(id = 1, isUsable = false)
        server.articles = listOf(unusable)

        sync()
        sync()

        assertEquals(listOf(unusable.hexId), server.requestedContentIds())
    }

    @Test
    fun `an article of an unknown feed is requested again only when the feed appears`() = runTest(testDispatcher) {
        setupAccount()
        val article = Article(id = 1, feedId = NEW_FEED_ID, isStarred = true)
        server.articles = listOf(article)

        sync()
        sync()
        assertEquals(listOf(article.hexId), server.requestedContentIds())

        server.feedIds += NEW_FEED_ID
        sync()
        assertEquals(mapOf(article.hexId to State(isRead = false, isBookmarked = true)), states())
    }

    @Test
    fun `an article the server lists but does not return is requested once`() = runTest(testDispatcher) {
        setupAccount()
        val (hidden, visible) = listOf(Article(id = 1), Article(id = 2))
        server.articles = listOf(hidden, visible)
        server.idsWithoutContent = setOf(hidden.id)

        sync()
        sync()

        assertEquals(setOf(visible.hexId), states().keys)
        assertEquals(1, server.requestedContentIds().count { it == hidden.hexId })
    }

    @Test
    fun `an empty content answer does not hide the articles from the next sync`() = runTest(testDispatcher) {
        setupAccount()
        val article = Article(id = 1)
        server.articles = listOf(article)
        server.isAnsweredEmpty = { true }
        sync()
        assertEquals(emptySet(), states().keys)

        server.isAnsweredEmpty = { false }
        sync()

        assertEquals(setOf(article.hexId), states().keys)
    }

    @Test
    fun `an article deleted locally comes back when it is bookmarked on another device`() = runTest(testDispatcher) {
        setupAccount()
        val article = Article(id = 1)
        storeAndDelete(article)
        server.articles = listOf(article.copy(isRead = true, isStarred = true))

        sync()

        assertEquals(mapOf(article.hexId to State(isRead = true, isBookmarked = true)), states())
    }

    @Test
    fun `signing in again brings back articles deleted under the previous account`() = runTest(testDispatcher) {
        setupAccount()
        val article = Article(id = 1)
        storeAndDelete(article)
        server.articles = listOf(article)

        gReaderRepository.login("testuser", "testpassword", SERVER_URL)
        gReaderRepository.sync()

        assertEquals(setOf(article.hexId), states().keys)
    }

    @Test
    fun `the back catalog of a new feed is not announced after a failed download`() = runTest(testDispatcher) {
        setupAccount(lastSyncDate = 1_600_000_000)
        databaseHelper.updateNotificationEnabledStatus(NEW_FEED_ID, true)
        server.feedIds += NEW_FEED_ID
        server.articles = (1L..150L).map { Article(id = it, feedId = NEW_FEED_ID) }
        server.isFailing = { it.path == ITEM_CONTENTS && server.requestedContentIds().size > 100 }
        sync()

        server.isFailing = { false }
        sync()

        assertEquals(150, states().size)
        assertEquals(emptyList(), databaseHelper.getArticlesToNotify())
    }

    @Test
    fun `an article the server publishes minutes after fetching it is announced`() = runTest(testDispatcher) {
        val lastSyncDate = 1_700_000_000L
        setupAccount(lastSyncDate)
        databaseHelper.updateNotificationEnabledStatus(FakeGReaderServer.DEFAULT_FEED_ID, true)
        val article = Article(id = 1, crawledSeconds = lastSyncDate - 5 * 60)
        server.articles = listOf(article)

        sync()

        assertEquals(listOf(article.hexId), databaseHelper.getArticlesToNotify().map { it.id })
    }

    @Test
    fun `a Miniflux article that arrives long after its publish date is downloaded and announced`() =
        runTest(testDispatcher) {
            val lastSyncDate = 1_700_000_000L
            setupAccount(lastSyncDate, provider = SyncAccounts.MINIFLUX)
            databaseHelper.updateNotificationEnabledStatus(FakeGReaderServer.DEFAULT_FEED_ID, true)
            val known = Article(id = 1, isRead = true)
            val late = Article(id = 2, publishedSeconds = lastSyncDate - 86_400, crawledSeconds = lastSyncDate + 60)
            store(listOf(known))
            server.articles = listOf(known, late)

            sync()

            assertEquals(State(isRead = false, isBookmarked = false), states()[late.hexId])
            assertEquals(listOf(late.hexId), databaseHelper.getArticlesToNotify().map { it.id })
        }

    @Test
    fun `an old BazQux article bookmarked on another device is requested with its long id`() =
        runTest(testDispatcher) {
            setupAccount(lastSyncDate = 1_700_000_000, provider = SyncAccounts.BAZQUX)
            val known = Article(id = 1, isRead = true)
            val bookmarked = Article(id = -5, crawledSeconds = 1_600_000_000, isRead = true, isStarred = true)
            store(listOf(known))
            server.articles = listOf(known, bookmarked)

            sync()

            assertEquals(State(isRead = true, isBookmarked = true), states()[bookmarked.hexId])
            assertEquals(
                listOf("tag:google.com,2005:reader/item/fffffffffffffffb"),
                server.requests.single { it.path == ITEM_CONTENTS }.itemIds,
            )
        }

    @Test
    fun `a sync without changes needs three requests on every service`() = runTest(testDispatcher) {
        server.articles = listOf(Article(id = 1), Article(id = 2, isRead = true, isStarred = true))
        listOf(SyncAccounts.FRESH_RSS, SyncAccounts.MINIFLUX, SyncAccounts.BAZQUX).forEach { provider ->
            setupAccount(provider = provider)
            sync()
            val requestsBefore = server.requests.size

            sync()

            assertEquals(
                listOf("/stream/items/ids", "/stream/items/ids", "/subscription/list"),
                server.requests.drop(requestsBefore).map { it.path }.sorted(),
                "Requests of $provider",
            )
        }
    }

    @Test
    fun `marking the timeline as read clears a backlog that is only partly downloaded`() = runTest(testDispatcher) {
        setupAccount()
        server.articles = (1L..1_500L).map { Article(id = it) }
        sync()
        assertEquals(1_000, states().size)

        feedActionsRepository.markAllFeedAsRead(FeedFilter.Timeline)
        sync()

        assertEquals(emptySet(), states().filterValues { !it.isRead }.keys)
        assertEquals(emptyList(), server.articles.filterNot { it.isRead })
        val largestEdit = server.requests.filter { it.path == "/edit-tag" }.maxOf { it.itemIds.size }
        assertTrue(largestEdit <= 1_000, "One request carried $largestEdit articles")
    }

    @Test
    fun `marking the timeline as read includes unread articles deleted locally`() = runTest(testDispatcher) {
        setupAccount()
        val article = Article(id = 1)
        storeAndDelete(article)
        server.articles = listOf(article)
        sync()

        feedActionsRepository.markAllFeedAsRead(FeedFilter.Timeline)
        advanceUntilIdle()

        assertEquals(listOf(article.copy(isRead = true)), server.articles)
    }

    @Test
    fun `marking the timeline as read leaves the feeds hidden from it unread`() = runTest(testDispatcher) {
        server.feedIds += NEW_FEED_ID
        setupAccount()
        val shown = Article(id = 1)
        val hidden = Article(id = 2, feedId = NEW_FEED_ID)
        val hiddenAndDeleted = Article(id = 3, feedId = NEW_FEED_ID)
        storeAndDelete(hiddenAndDeleted)
        databaseHelper.insertFeedSourcePreference(
            feedSourceId = NEW_FEED_ID,
            articleOpenMode = ArticleOpenMode.DEFAULT,
            isHidden = true,
            isPinned = false,
            isNotificationEnabled = false,
            isHideImagesEnabled = false,
        )
        server.articles = listOf(shown, hidden, hiddenAndDeleted)
        sync()

        feedActionsRepository.markAllFeedAsRead(FeedFilter.Timeline)
        advanceUntilIdle()

        assertEquals(listOf(hidden, hiddenAndDeleted), server.articles.filterNot { it.isRead })
    }

    private suspend fun storeAndDelete(article: Article) {
        store(listOf(article))
        databaseHelper.deleteOldFeedItems(
            timeThreshold = (article.publishedSeconds + 1) * 1_000,
            feedFilter = FeedFilter.Timeline,
        )
        assertEquals(emptySet(), states().keys)
    }

    private data class State(val isRead: Boolean, val isBookmarked: Boolean)

    private suspend fun TestScope.sync() {
        feedFetcherRepository.fetchFeeds()
        advanceUntilIdle()
    }

    private suspend fun setupAccount(
        lastSyncDate: Long? = null,
        provider: SyncAccounts = SyncAccounts.FRESH_RSS,
    ) {
        server.provider = provider
        settings.setSyncAccountType(provider)
        settings.setSyncUsername("testuser")
        settings.setSyncPwd("testpassword")
        settings.setSyncUrl(SERVER_URL)
        lastSyncDate?.let { settings.setLastSyncDate(it) }
        databaseHelper.insertFeedSource(server.feedIds.map { feedSource(it).toParsedFeedSource() })
        databaseHelper.updateLastSyncTimestamps(server.feedIds, lastSyncTimestamp = 1)
    }

    private suspend fun store(articles: List<Article>) = databaseHelper.insertFeedItems(
        feedItems = articles.map { article ->
            FeedItem(
                id = article.hexId,
                url = "https://example.com/${article.hexId}",
                title = "Article ${article.id}",
                subtitle = null,
                content = null,
                imageUrl = null,
                feedSource = feedSource(article.feedId),
                pubDateMillis = article.publishedSeconds * 1_000,
                isRead = article.isRead,
                dateString = null,
                commentsUrl = null,
                isBookmarked = article.isStarred,
            )
        },
        lastSyncTimestamp = 1,
    )

    private suspend fun states(): Map<String, State> = databaseHelper.getFeedItems(
        feedFilter = FeedFilter.Timeline,
        pageSize = 20_000,
        showReadItems = true,
        sortOrder = FeedOrder.NEWEST_FIRST,
    ).associate { it.url_hash to State(isRead = it.is_read, isBookmarked = it.is_bookmarked) }

    private fun feedSource(id: String) = FeedSource(
        id = id,
        url = "https://example.com/$id.xml",
        title = id,
        category = null,
        lastSyncTimestamp = 1,
        logoUrl = null,
        websiteUrl = "https://example.com/$id",
        fetchFailed = false,
        articleOpenMode = ArticleOpenMode.DEFAULT,
        isHiddenFromTimeline = false,
        isPinned = false,
        isNotificationEnabled = false,
        isHideImagesEnabled = false,
    )

    private companion object {
        const val NEW_FEED_ID = "feed/2"
        const val ITEM_CONTENTS = "/stream/items/contents"
        const val SERVER_URL = "https://reader.example.com/api/greader.php/"
    }
}

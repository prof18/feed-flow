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
        server = FakeGReaderServer(SyncAccounts.FRESH_RSS)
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

    private data class State(val isRead: Boolean, val isBookmarked: Boolean)

    private suspend fun TestScope.sync() {
        feedFetcherRepository.fetchFeeds()
        advanceUntilIdle()
    }

    private suspend fun setupAccount(lastSyncDate: Long? = null) {
        settings.setSyncAccountType(SyncAccounts.FRESH_RSS)
        settings.setSyncUsername("testuser")
        settings.setSyncPwd("testpassword")
        settings.setSyncUrl(SERVER_URL)
        lastSyncDate?.let { settings.setLastSyncDate(it) }
        databaseHelper.insertFeedSource(server.feedIds.map { feedSource(it).toParsedFeedSource() })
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
        const val SERVER_URL = "https://reader.example.com/api/greader.php/"
    }
}

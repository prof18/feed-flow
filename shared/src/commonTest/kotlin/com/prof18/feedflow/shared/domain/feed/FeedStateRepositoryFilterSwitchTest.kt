package com.prof18.feedflow.shared.domain.feed

import app.cash.sqldelight.db.SqlDriver
import app.cash.turbine.test
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedItem
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.shared.domain.feed.FeedStateRepository.Companion.FEED_DB_PAGE_SIZE
import com.prof18.feedflow.shared.presentation.model.DatabaseError
import com.prof18.feedflow.shared.test.FailableSqlDriver
import com.prof18.feedflow.shared.test.HoldableDispatcher
import com.prof18.feedflow.shared.test.KoinTestBase
import com.prof18.feedflow.shared.test.TestDispatcherProvider.testDispatcher
import com.prof18.feedflow.shared.test.buildFeedItem
import com.prof18.feedflow.shared.test.buildFeedItemsForSource
import com.prof18.feedflow.shared.test.createInMemoryDriver
import com.prof18.feedflow.shared.test.generators.CategoryGenerator
import com.prof18.feedflow.shared.test.generators.FeedSourceGenerator
import com.prof18.feedflow.shared.test.insertFeedSourceWithCategory
import com.prof18.feedflow.shared.test.koin.TestModules
import com.prof18.feedflow.shared.test.testLogger
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.koin.core.module.Module
import org.koin.dsl.module
import org.koin.test.inject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import com.prof18.feedflow.core.model.DatabaseError as DatabaseErrorCode

class FeedStateRepositoryFilterSwitchTest : KoinTestBase() {

    private val repository: FeedStateRepository by inject()
    private val databaseHelper: DatabaseHelper by inject()

    private val queries = HoldableDispatcher()
    private val failableDriver = FailableSqlDriver(createInMemoryDriver())

    private val feedA = createSource("a")
    private val feedB = createSource("b")
    private val articlesOfA = buildFeedItemsForSource(feedA, count = ARTICLES_PER_FEED, startTimestamp = 9_000_000)
    private val articlesOfB = buildFeedItemsForSource(feedB, count = ARTICLES_PER_FEED, startTimestamp = 5_000_000)

    override fun getTestModules(): List<Module> =
        TestModules.createTestModules() + module {
            single<SqlDriver> { failableDriver }
            single {
                DatabaseHelper(
                    sqlDriver = get(),
                    backgroundDispatcher = queries,
                    logger = testLogger,
                    liveQueryGate = get(),
                )
            }
        }

    @Test
    fun `the last selected feed wins when the query of the previous one finishes later`() = runSwitchTest {
        seed()
        repository.getFeeds()

        queries.hold = true
        launch { repository.updateFeedFilter(FeedFilter.Source(feedA)) }
        launch { repository.updateFeedFilter(FeedFilter.Source(feedB)) }
        queries.release(index = 1)
        queries.releaseAll()

        assertEquals(articlesOfB.take(PAGE_SIZE).ids(), repository.feedState.value.ids())

        repository.loadMoreFeeds()

        assertEquals(articlesOfB.ids(), repository.feedState.value.ids())
    }

    @Test
    fun `a next page of the previous feed is not added to the new one`() = runSwitchTest {
        seed()
        repository.updateFeedFilter(FeedFilter.Source(feedA))

        queries.hold = true
        launch { repository.loadMoreFeeds() }
        launch { repository.updateFeedFilter(FeedFilter.Source(feedB)) }
        queries.release(index = 1)
        queries.hold = false
        repository.loadMoreFeeds()
        queries.releaseAll()

        assertEquals(articlesOfB.ids(), repository.feedState.value.ids())
    }

    @Test
    fun `selecting a feed clears the previous articles until its first page is loaded`() = runSwitchTest {
        seed()
        repository.updateFeedFilter(FeedFilter.Source(feedA))
        assertShowsFirstPage(FeedFilter.Source(feedA), articlesOfA)

        assertClearedUntilLoaded(FeedFilter.Source(feedB), articlesOfB) {
            repository.updateFeedFilter(FeedFilter.Source(feedB))
        }
        assertClearedUntilLoaded(FeedFilter.Source(feedA), articlesOfA, hasLookup = true) {
            repository.updateFeedSourceFilter(feedA.id)
        }
        val categoryOfB = requireNotNull(feedB.category)
        assertClearedUntilLoaded(FeedFilter.Category(categoryOfB), articlesOfB, hasLookup = true) {
            repository.updateCategoryFilter(categoryOfB.id)
        }
    }

    @Test
    fun `a feed whose first page fails stays empty and reports one error`() = runSwitchTest {
        seed()
        repository.updateFeedFilter(FeedFilter.Source(feedA))

        repository.errorState.test {
            failableDriver.failReads = true
            repository.updateFeedFilter(FeedFilter.Source(feedB))
            failableDriver.failReads = false

            assertEquals(DatabaseError(DatabaseErrorCode.FeedRetrievalFailed), awaitItem())
            expectNoEvents()
        }

        val state = repository.feedListState.value
        assertEquals(FeedFilter.Source(feedB), state.feedFilter)
        assertEquals(emptyList(), state.items.ids())
        assertFalse(state.isSwitchingFeed)
    }

    @Test
    fun `reloading or selecting the same feed again keeps its list while the query runs`() = runSwitchTest {
        seed()
        repository.updateFeedFilter(FeedFilter.Source(feedA))

        queries.hold = true
        launch { repository.getFeeds() }
        assertShowsFirstPage(FeedFilter.Source(feedA), articlesOfA)
        queries.releaseAll()

        val syncedFeedA = feedA.copy(lastSyncTimestamp = 42)
        queries.hold = true
        launch { repository.updateFeedFilter(FeedFilter.Source(syncedFeedA)) }
        assertShowsFirstPage(FeedFilter.Source(syncedFeedA), articlesOfA)
        queries.releaseAll()
    }

    @Test
    fun `renaming the selected feed while its first page loads still shows its articles`() = runSwitchTest {
        seed()
        repository.updateFeedFilter(FeedFilter.Source(feedA))

        queries.hold = true
        launch { repository.updateFeedFilter(FeedFilter.Source(feedB)) }
        repository.updateCurrentFilterName("Renamed")
        queries.releaseAll()

        assertShowsFirstPage(FeedFilter.Source(feedB.copy(title = "Renamed")), articlesOfB)
    }

    @Test
    fun `the articles of a feed being loaded are not counted as new`() = runSwitchTest {
        seed()
        repository.updateFeedFilter(FeedFilter.Source(feedA))

        queries.hold = true
        launch { repository.updateFeedFilter(FeedFilter.Source(feedB)) }
        // The query of the switch stays held: only what the refresh started may run.
        queries.hold = false
        repository.refreshPendingNewArticlesCount()
        assertEquals(0, repository.pendingNewArticlesState.value)

        queries.releaseAll()
        assertEquals(0, repository.pendingNewArticlesState.value)
    }

    @Test
    fun `a sync right after a switch updates the new feed even if the previous one was scrolled`() = runSwitchTest {
        seed()
        repository.updateFeedFilter(FeedFilter.Source(feedA))
        repository.setFeedListAwayFromTop(true)
        repository.updateFeedFilter(FeedFilter.Source(feedB))

        val newArticle = buildFeedItem(id = "b-new", title = "New", pubDateMillis = 6_000_000, source = feedB)
        databaseHelper.insertFeedItems(listOf(newArticle), lastSyncTimestamp = 0)
        repository.publishFetchedFeeds()

        assertEquals("b-new", repository.feedListState.value.items.first().id)
        assertEquals(0, repository.pendingNewArticlesState.value)
    }

    // A query still held when an assertion fails would keep the test waiting until it times out.
    private fun runSwitchTest(testBody: suspend TestScope.() -> Unit) = runTest(testDispatcher) {
        try {
            testBody()
        } finally {
            queries.releaseAll()
        }
    }

    private fun TestScope.assertClearedUntilLoaded(
        expectedFilter: FeedFilter,
        expectedArticles: List<FeedItem>,
        hasLookup: Boolean = false,
        select: suspend () -> Unit,
    ) {
        queries.hold = true
        launch { select() }
        if (hasLookup) queries.release()

        val loading = repository.feedListState.value
        assertEquals(expectedFilter.id(), loading.feedFilter.id())
        assertEquals(emptyList(), loading.items.ids())
        assertTrue(loading.isSwitchingFeed)

        queries.releaseAll()
        val loaded = repository.feedListState.value
        assertEquals(expectedArticles.take(PAGE_SIZE).ids(), loaded.items.ids())
        assertFalse(loaded.isSwitchingFeed)
    }

    private fun assertShowsFirstPage(expectedFilter: FeedFilter, expectedArticles: List<FeedItem>) {
        val state = repository.feedListState.value
        assertEquals(expectedFilter, state.feedFilter)
        assertEquals(expectedArticles.take(PAGE_SIZE).ids(), state.items.ids())
        assertFalse(state.isSwitchingFeed)
    }

    private fun FeedFilter.id(): String = when (this) {
        is FeedFilter.Source -> feedSource.id
        is FeedFilter.Category -> feedCategory.id
        else -> toString()
    }

    private suspend fun seed() {
        databaseHelper.insertFeedSourceWithCategory(feedA)
        databaseHelper.insertFeedSourceWithCategory(feedB)
        databaseHelper.insertFeedItems(articlesOfA + articlesOfB, lastSyncTimestamp = 0)
    }

    private fun createSource(id: String): FeedSource = FeedSourceGenerator.feedSource(
        id = id,
        title = id,
        url = "https://example.com/$id.xml",
        category = CategoryGenerator.category(id = "category-$id", title = "category-$id"),
    )

    private fun List<FeedItem>.ids(): List<String> = map { it.id }

    private companion object {
        val PAGE_SIZE = FEED_DB_PAGE_SIZE.toInt()
        const val ARTICLES_PER_FEED = 50
    }
}

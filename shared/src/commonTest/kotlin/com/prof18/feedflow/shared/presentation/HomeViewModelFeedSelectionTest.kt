package com.prof18.feedflow.shared.presentation

import app.cash.turbine.test
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.model.FeedOrder
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.VisibleFeedItem
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.shared.data.SettingsRepository
import com.prof18.feedflow.shared.presentation.model.NextFeedPreviewState
import com.prof18.feedflow.shared.test.HoldableDispatcher
import com.prof18.feedflow.shared.test.KoinTestBase
import com.prof18.feedflow.shared.test.TestDispatcherProvider.testDispatcher
import com.prof18.feedflow.shared.test.buildFeedItemsForSource
import com.prof18.feedflow.shared.test.generators.FeedSourceGenerator
import com.prof18.feedflow.shared.test.insertFeedSourceWithCategory
import com.prof18.feedflow.shared.test.testLogger
import com.prof18.feedflow.shared.test.toParsedFeedSource
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.koin.core.module.Module
import org.koin.dsl.module
import org.koin.test.get
import org.koin.test.inject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HomeViewModelFeedSelectionTest : KoinTestBase() {

    private val databaseHelper: DatabaseHelper by inject()
    private val settingsRepository: SettingsRepository by inject()

    private val queries = HoldableDispatcher()

    override fun getTestModules(): List<Module> = super.getTestModules() + module {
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
    fun `the last selected feed wins while the scrolled articles of the first tap are being saved`() =
        runTest(testDispatcher) {
            assertLastSelectionWins { viewModel, feed -> viewModel.onFeedFilterSelected(FeedFilter.Source(feed)) }
        }

    @Test
    fun `the last selected feed wins over a link to another feed that is still being looked up`() =
        runTest(testDispatcher) {
            assertLastSelectionWins { viewModel, feed -> viewModel.updateFeedSourceFilter(feed.id) }
        }

    @Test
    fun `the unread count of the previous feed is not shown for the new one`() = runTest(testDispatcher) {
        val firstFeed = createFeedSource("first")
        val lastFeed = createFeedSource("last")
        databaseHelper.insertFeedSource(listOf(firstFeed, lastFeed).map { it.toParsedFeedSource() })
        databaseHelper.insertFeedItems(
            buildFeedItemsForSource(firstFeed, count = 2, startTimestamp = 9000) +
                buildFeedItemsForSource(lastFeed, count = 1, startTimestamp = 2000),
            lastSyncTimestamp = 0,
        )
        val viewModel = get<HomeViewModel>()
        viewModel.onFeedFilterSelected(FeedFilter.Source(firstFeed))
        advanceUntilIdle()

        viewModel.unreadCountFlow.test {
            val countOfFirst = awaitItem()
            assertEquals(2, countOfFirst.countFor(viewModel.feedListState.value))

            queries.hold = true
            viewModel.onFeedFilterSelected(FeedFilter.Source(lastFeed))
            val whileLoading = countOfFirst.countFor(viewModel.feedListState.value)
            queries.releaseAll()

            assertNull(whileLoading)
            assertEquals(1, awaitItem().countFor(viewModel.feedListState.value))
        }
    }

    @Test
    fun `the next feed follows what is read and what arrives while a category stays selected`() =
        runTest(testDispatcher) {
            val news = FeedSourceGenerator.feedSourceWithCategory(id = "news", categoryId = "a", categoryName = "A")
            val tech = FeedSourceGenerator.feedSourceWithCategory(id = "tech", categoryId = "b", categoryName = "B")
            databaseHelper.insertFeedSourceWithCategory(news)
            databaseHelper.insertFeedSourceWithCategory(tech)
            val articles = buildFeedItemsForSource(tech, count = 2, startTimestamp = 2000)
            databaseHelper.insertFeedItems(articles.take(1), lastSyncTimestamp = 0)
            val viewModel = get<HomeViewModel>()

            viewModel.onFeedFilterSelected(FeedFilter.Category(requireNotNull(news.category)))
            advanceUntilIdle()
            assertEquals("B", viewModel.nextFeedTitle())

            databaseHelper.markAsRead(listOf(FeedItemId(articles.first().id)))
            advanceUntilIdle()
            assertNull(viewModel.nextFeedTitle())

            databaseHelper.insertFeedItems(articles.drop(1), lastSyncTimestamp = 0)
            advanceUntilIdle()
            assertEquals("B", viewModel.nextFeedTitle())
        }

    private fun HomeViewModel.nextFeedTitle(): String? =
        (nextFeedPreviewState.value as? NextFeedPreviewState.NextFeedPreviewEnabledState)?.title

    private suspend fun TestScope.assertLastSelectionWins(selectFirst: (HomeViewModel, FeedSource) -> Unit) {
        settingsRepository.setMarkFeedAsReadWhenScrolling(true)
        val firstFeed = createFeedSource("first")
        val lastFeed = createFeedSource("last")
        databaseHelper.insertFeedSource(listOf(firstFeed, lastFeed).map { it.toParsedFeedSource() })
        databaseHelper.insertFeedItems(
            buildFeedItemsForSource(firstFeed, count = 3, startTimestamp = 9000) +
                buildFeedItemsForSource(lastFeed, count = 2, startTimestamp = 2000),
            lastSyncTimestamp = 0,
        )
        val viewModel = get<HomeViewModel>()
        advanceUntilIdle()
        viewModel.onVisibleFeedItemsChanged(
            listOf(VisibleFeedItem(id = "first-0", index = 0), VisibleFeedItem(id = "first-1", index = 1)),
        )
        viewModel.onVisibleFeedItemsChanged(
            listOf(VisibleFeedItem(id = "first-1", index = 1), VisibleFeedItem(id = "first-2", index = 2)),
        )

        queries.hold = true
        selectFirst(viewModel, firstFeed)
        viewModel.onFeedFilterSelected(FeedFilter.Source(lastFeed))
        queries.releaseNewestFirst()
        advanceUntilIdle()

        assertEquals(FeedFilter.Source(lastFeed), viewModel.currentFeedFilter.value)
        assertEquals(listOf("last-0", "last-1"), viewModel.feedState.value.map { it.id })
        val readArticles = databaseHelper.getFeedItems(
            feedFilter = FeedFilter.Read,
            pageSize = 10,
            showReadItems = true,
            sortOrder = FeedOrder.NEWEST_FIRST,
        )
        assertEquals(listOf("first-0"), readArticles.map { it.url_hash })
    }

    private fun createFeedSource(id: String): FeedSource = FeedSourceGenerator.feedSource(
        id = id,
        title = id,
        url = "https://example.com/$id.xml",
    )
}

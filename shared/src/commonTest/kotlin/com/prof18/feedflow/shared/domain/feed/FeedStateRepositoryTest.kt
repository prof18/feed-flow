package com.prof18.feedflow.shared.domain.feed

import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.model.FeedOrder
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.shared.data.FeedAppearanceSettingsRepository
import com.prof18.feedflow.shared.test.KoinTestBase
import com.prof18.feedflow.shared.test.TestDispatcherProvider.testDispatcher
import com.prof18.feedflow.shared.test.buildFeedItem
import com.prof18.feedflow.shared.test.generators.FeedSourceGenerator
import com.prof18.feedflow.shared.test.toParsedFeedSource
import kotlinx.coroutines.test.runTest
import org.koin.test.inject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FeedStateRepositoryTest : KoinTestBase() {

    private val repository: FeedStateRepository by inject()
    private val databaseHelper: DatabaseHelper by inject()
    private val appearanceSettingsRepository: FeedAppearanceSettingsRepository by inject()

    @Test
    fun `pending count includes items missing from current snapshot`() = runTest(testDispatcher) {
        val source = createSource("source-1")
        insertSources(source)
        insertItem("existing", 1, source)
        repository.getFeeds()
        insertItem("new-item", 2, source)

        repository.refreshPendingNewArticlesCount()

        assertEquals(1, repository.pendingNewArticlesState.value)
    }

    @Test
    fun `pending count is zero when snapshot matches first page`() = runTest(testDispatcher) {
        val source = createSource("source-1")
        insertSources(source)
        insertItem("item-1", 1, source)
        repository.getFeeds()

        repository.refreshPendingNewArticlesCount()

        assertEquals(0, repository.pendingNewArticlesState.value)
    }

    @Test
    fun `pending count respects current source filter`() = runTest(testDispatcher) {
        val selectedSource = createSource("source-1")
        val otherSource = createSource("source-2")
        insertSources(selectedSource, otherSource)
        insertItem("selected-item", 1, selectedSource)
        repository.updateFeedSourceFilter(selectedSource.id)
        insertItem("other-item", 2, otherSource)

        repository.refreshPendingNewArticlesCount()

        assertEquals(0, repository.pendingNewArticlesState.value)
    }

    @Test
    fun `pending count includes new items for oldest first order`() = runTest(testDispatcher) {
        appearanceSettingsRepository.setFeedOrder(FeedOrder.OLDEST_FIRST)
        val source = createSource("source-1")
        insertSources(source)
        insertItem("existing", 1, source)
        repository.getFeeds()
        insertItem("new-item", 2, source)

        repository.refreshPendingNewArticlesCount()

        assertEquals(1, repository.pendingNewArticlesState.value)
    }

    @Test
    fun `pending count ignores existing articles past the loaded oldest first page`() = runTest(testDispatcher) {
        appearanceSettingsRepository.setFeedOrder(FeedOrder.OLDEST_FIRST)
        val source = createSource("source-1")
        insertSources(source)
        repeat(FeedStateRepository.FEED_DB_PAGE_SIZE.toInt() + 1) { index ->
            insertItem("existing-$index", index.toLong() + 1, source)
        }
        repository.getFeeds()

        repository.refreshPendingNewArticlesCount()
        assertEquals(0, repository.pendingNewArticlesState.value)

        insertItem("new-item", 1_000, source)
        repository.refreshPendingNewArticlesCount()
        assertEquals(1, repository.pendingNewArticlesState.value)
    }

    @Test
    fun `pending count ignores older articles that move up when the newest are read`() = runTest(testDispatcher) {
        val source = createSource("source-1")
        insertSources(source)
        repeat(FeedStateRepository.FEED_DB_PAGE_SIZE.toInt() + 5) { index ->
            insertItem("existing-$index", index.toLong() + 1, source)
        }
        repository.getFeeds()
        databaseHelper.markAsRead(repository.feedState.value.take(5).map { FeedItemId(it.id) })

        repository.refreshPendingNewArticlesCount()
        assertEquals(0, repository.pendingNewArticlesState.value)

        insertItem("new-item", 1_000, source)
        repository.refreshPendingNewArticlesCount()
        assertEquals(1, repository.pendingNewArticlesState.value)
    }

    @Test
    fun `publishing feeds resets pending count`() = runTest(testDispatcher) {
        val source = createSource("source-1")
        insertSources(source)
        insertItem("existing", 1, source)
        repository.getFeeds()
        insertItem("new-item", 2, source)
        repository.refreshPendingNewArticlesCount()
        assertEquals(1, repository.pendingNewArticlesState.value)

        repository.getFeeds()

        assertEquals(0, repository.pendingNewArticlesState.value)
    }

    @Test
    fun `publishing fetched feeds reloads the list when at top`() = runTest(testDispatcher) {
        val source = createSource("source-1")
        insertSources(source)
        insertItem("existing", 1, source)
        repository.getFeeds()
        insertItem("new-item", 2, source)

        repository.publishFetchedFeeds()

        assertEquals(setOf("existing", "new-item"), repository.feedState.value.map { it.id }.toSet())
        assertEquals(0, repository.pendingNewArticlesState.value)
    }

    @Test
    fun `publishing fetched feeds keeps the list when away from top`() = runTest(testDispatcher) {
        val source = createSource("source-1")
        insertSources(source)
        insertItem("existing", 1, source)
        repository.getFeeds()
        val initialVersion = repository.feedListVersion.value
        insertItem("new-item", 2, source)
        repository.setFeedListAwayFromTop(true)

        repository.publishFetchedFeeds()

        assertEquals(listOf("existing"), repository.feedState.value.map { it.id })
        assertEquals(1, repository.pendingNewArticlesState.value)
        assertEquals(initialVersion, repository.feedListVersion.value)
    }

    @Test
    fun `publishing fetched feeds reloads an empty list even when last reported away from top`() =
        runTest(testDispatcher) {
            val source = createSource("source-1")
            insertSources(source)
            repository.getFeeds()
            // The list was scrolled down before every article was read and hidden: the empty
            // view replaced it without ever reporting a return to the top.
            repository.setFeedListAwayFromTop(true)
            insertItem("new-item", 2, source)

            repository.publishFetchedFeeds()

            assertEquals(listOf("new-item"), repository.feedState.value.map { it.id })
            assertEquals(0, repository.pendingNewArticlesState.value)
        }

    @Test
    fun `returning to top reports a deferred update`() = runTest(testDispatcher) {
        val source = createSource("source-1")
        insertSources(source)
        insertItem("existing", 1, source)
        repository.getFeeds()
        insertItem("new-item", 2, source)
        repository.setFeedListAwayFromTop(true)
        repository.publishFetchedFeeds()

        assertTrue(repository.setFeedListAwayFromTop(false))
    }

    @Test
    fun `returning to top without a deferred update reports nothing`() = runTest(testDispatcher) {
        repository.setFeedListAwayFromTop(true)

        assertFalse(repository.setFeedListAwayFromTop(false))
    }

    @Test
    fun `reloading clears the deferred update`() = runTest(testDispatcher) {
        val source = createSource("source-1")
        insertSources(source)
        insertItem("existing", 1, source)
        repository.getFeeds()
        insertItem("new-item", 2, source)
        repository.setFeedListAwayFromTop(true)
        repository.publishFetchedFeeds()

        repository.getFeeds()

        assertFalse(repository.setFeedListAwayFromTop(false))
    }

    @Test
    fun `returning to top reports a deferred update with no new articles`() = runTest(testDispatcher) {
        val source = createSource("source-1")
        insertSources(source)
        insertItem("existing", 1, source)
        repository.getFeeds()
        repository.setFeedListAwayFromTop(true)

        repository.publishFetchedFeeds()

        assertEquals(0, repository.pendingNewArticlesState.value)
        assertTrue(repository.setFeedListAwayFromTop(false))
    }

    private suspend fun insertSources(vararg sources: FeedSource) {
        databaseHelper.insertFeedSource(sources.map { it.toParsedFeedSource() })
    }

    private suspend fun insertItem(id: String, timestamp: Long, source: FeedSource) {
        databaseHelper.insertFeedItems(
            listOf(buildFeedItem(id = id, title = id, pubDateMillis = timestamp, source = source)),
            lastSyncTimestamp = 0,
        )
    }

    private fun createSource(id: String): FeedSource = FeedSourceGenerator.feedSource(
        id = id,
        url = "https://example.com/$id.xml",
        title = id,
        category = null,
    )
}

package com.prof18.feedflow.shared.presentation

import app.cash.turbine.test
import com.prof18.feedflow.core.model.CategoryId
import com.prof18.feedflow.core.model.CategoryName
import com.prof18.feedflow.core.model.CategoryNameValidationResult
import com.prof18.feedflow.core.model.FeedOperation
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.FeedSourceCategory
import com.prof18.feedflow.core.model.FeedSyncError
import com.prof18.feedflow.core.model.ParsedFeedSource
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.shared.domain.feed.FeedStateRepository
import com.prof18.feedflow.shared.presentation.model.DatabaseError
import com.prof18.feedflow.shared.presentation.model.DeleteFeedSourceError
import com.prof18.feedflow.shared.presentation.model.SyncError
import com.prof18.feedflow.shared.presentation.model.UIErrorState
import com.prof18.feedflow.shared.test.KoinTestBase
import com.prof18.feedflow.shared.test.TestDispatcherProvider.testDispatcher
import com.prof18.feedflow.shared.test.generators.FeedItemGenerator
import com.prof18.feedflow.shared.test.generators.FeedSourceGenerator
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.koin.test.inject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import com.prof18.feedflow.core.model.DatabaseError as DatabaseErrorCode

class FeedSourceListViewModelTest : KoinTestBase() {

    private val viewModel: FeedSourceListViewModel by inject()
    private val feedStateRepository: FeedStateRepository by inject()
    private val databaseHelper: DatabaseHelper by inject()

    @Test
    fun `initial state is empty`() = runTest(testDispatcher) {
        assertTrue(viewModel.feedSourcesState.value.isEmpty())
    }

    @Test
    fun `an empty database stops loading and stays empty`() = runTest(testDispatcher) {
        advanceUntilIdle()

        val state = viewModel.feedSourcesState.value
        assertFalse(state.isLoading)
        assertTrue(state.isEmpty())
    }

    @Test
    fun `toggling a category keeps the loaded state`() = runTest(testDispatcher) {
        val techCategory = FeedSourceCategory(id = "tech", title = "Tech")
        insertFeedSources(databaseHelper, createFeedSource(id = "tech-source", title = "Tech", category = techCategory))
        advanceUntilIdle()

        viewModel.expandCategory(CategoryId("tech"))

        assertFalse(viewModel.feedSourcesState.value.isLoading)
    }

    @Test
    fun `uncategorized feed sources are sorted by title`() = runTest(testDispatcher) {
        val sourceB = createFeedSource(id = "source-b", title = "Beta")
        val sourceA = createFeedSource(id = "source-a", title = "Alpha")
        insertFeedSources(databaseHelper, sourceB, sourceA)

        advanceUntilIdle()

        val state = viewModel.feedSourcesState.value
        assertEquals(listOf("Alpha", "Beta"), state.feedSourcesWithoutCategory.map { it.title })
        assertTrue(state.feedSourcesWithCategory.isEmpty())
    }

    @Test
    fun `feed sources with categories are grouped`() = runTest(testDispatcher) {
        val techCategory = FeedSourceCategory(id = "tech", title = "Tech")
        val newsCategory = FeedSourceCategory(id = "news", title = "News")
        val techSource = createFeedSource(id = "tech-source", title = "Tech Source", category = techCategory)
        val newsSource = createFeedSource(id = "news-source", title = "News Source", category = newsCategory)

        insertFeedSources(databaseHelper, techSource, newsSource)

        advanceUntilIdle()

        val grouped = viewModel.feedSourcesState.value.feedSourcesWithCategory.associate { state ->
            state.categoryId to state.feedSources.map { it.id }
        }

        assertEquals(setOf(CategoryId("tech"), CategoryId("news")), grouped.keys)
        assertEquals(listOf(techSource.id), grouped[CategoryId("tech")])
        assertEquals(listOf(newsSource.id), grouped[CategoryId("news")])
    }

    @Test
    fun `mixed uncategorized and categorized feed sources expose no category section`() = runTest(testDispatcher) {
        val techCategory = FeedSourceCategory(id = "tech", title = "Tech")
        val uncategorizedSource = createFeedSource(id = "uncategorized-source", title = "Uncategorized Source")
        val techSource = createFeedSource(id = "tech-source", title = "Tech Source", category = techCategory)

        insertFeedSources(databaseHelper, uncategorizedSource, techSource)
        advanceUntilIdle()

        val state = viewModel.feedSourcesState.value
        val grouped = state.feedSourcesWithCategory.associate { feedSourceState ->
            feedSourceState.categoryId to feedSourceState.feedSources.map { it.id }
        }
        assertTrue(state.feedSourcesWithoutCategory.isEmpty())
        assertEquals(listOf(uncategorizedSource.id), grouped[null])
        assertEquals(listOf(techSource.id), grouped[CategoryId("tech")])
    }

    @Test
    fun `feed source categories are sorted by position`() = runTest(testDispatcher) {
        val alphaCategory = FeedSourceCategory(id = "alpha", title = "Alpha")
        val betaCategory = FeedSourceCategory(id = "beta", title = "Beta")
        val alphaSource = createFeedSource(id = "alpha-source", title = "Alpha Source", category = alphaCategory)
        val betaSource = createFeedSource(id = "beta-source", title = "Beta Source", category = betaCategory)

        insertFeedSources(databaseHelper, alphaSource, betaSource)
        databaseHelper.updateCategoryPositions(listOf("beta" to 0, "alpha" to 1))
        advanceUntilIdle()

        val categoryNames = viewModel.feedSourcesState.value.feedSourcesWithCategory.map { it.categoryName }
        assertEquals(listOf("Beta", "Alpha"), categoryNames)
    }

    @Test
    fun `reorderCategories persists category positions`() = runTest(testDispatcher) {
        val alphaCategory = FeedSourceCategory(id = "alpha", title = "Alpha")
        val betaCategory = FeedSourceCategory(id = "beta", title = "Beta")
        val alphaSource = createFeedSource(id = "alpha-source", title = "Alpha Source", category = alphaCategory)
        val betaSource = createFeedSource(id = "beta-source", title = "Beta Source", category = betaCategory)

        insertFeedSources(databaseHelper, alphaSource, betaSource)
        advanceUntilIdle()

        viewModel.reorderCategories(viewModel.feedSourcesState.value.feedSourcesWithCategory.reversed())
        advanceUntilIdle()

        val savedCategories = databaseHelper.getFeedSourceCategories()
        assertEquals(listOf("Beta", "Alpha"), savedCategories.map { it.title })
        assertEquals(listOf(0, 1), savedCategories.map { it.position })
    }

    @Test
    fun `reorderCategories updates observed state immediately`() = runTest(testDispatcher) {
        val alphaCategory = FeedSourceCategory(id = "alpha", title = "Alpha")
        val betaCategory = FeedSourceCategory(id = "beta", title = "Beta")
        val alphaSource = createFeedSource(id = "alpha-source", title = "Alpha Source", category = alphaCategory)
        val betaSource = createFeedSource(id = "beta-source", title = "Beta Source", category = betaCategory)

        insertFeedSources(databaseHelper, alphaSource, betaSource)
        advanceUntilIdle()

        viewModel.reorderCategories(viewModel.feedSourcesState.value.feedSourcesWithCategory.reversed())

        val categoryNames = viewModel.feedSourcesState.value.feedSourcesWithCategory.map { it.categoryName }
        assertEquals(listOf("Beta", "Alpha"), categoryNames)
    }

    @Test
    fun `reorderCategories persists uncategorized group position`() = runTest(testDispatcher) {
        val techCategory = FeedSourceCategory(id = "tech", title = "Tech")
        val uncategorizedSource = createFeedSource(id = "uncategorized-source", title = "Uncategorized Source")
        val techSource = createFeedSource(id = "tech-source", title = "Tech Source", category = techCategory)

        insertFeedSources(databaseHelper, uncategorizedSource, techSource)
        advanceUntilIdle()

        val initialCategoryNames = viewModel.feedSourcesState.value.feedSourcesWithCategory.map { it.categoryName }
        assertEquals(listOf(null, "Tech"), initialCategoryNames)

        viewModel.reorderCategories(viewModel.feedSourcesState.value.feedSourcesWithCategory.reversed())
        advanceUntilIdle()

        val categoryNames = viewModel.feedSourcesState.value.feedSourcesWithCategory.map { it.categoryName }
        assertEquals(listOf("Tech", null), categoryNames)
        assertEquals(0, databaseHelper.getFeedSourceCategories().single().position)
    }

    @Test
    fun `reorderFeedSources persists feed source positions`() = runTest(testDispatcher) {
        val techCategory = FeedSourceCategory(id = "tech", title = "Tech")
        val alphaSource = createFeedSource(id = "alpha-source", title = "Alpha Source", category = techCategory)
        val betaSource = createFeedSource(id = "beta-source", title = "Beta Source", category = techCategory)

        insertFeedSources(databaseHelper, alphaSource, betaSource)
        advanceUntilIdle()

        val feedSources = viewModel.feedSourcesState.value.feedSourcesWithCategory.first().feedSources
        viewModel.reorderFeedSources(feedSources.reversed())
        advanceUntilIdle()

        assertEquals(0, databaseHelper.getFeedSource(betaSource.id)?.position)
        assertEquals(1, databaseHelper.getFeedSource(alphaSource.id)?.position)
    }

    @Test
    fun `reorderFeedSources updates observed state immediately`() = runTest(testDispatcher) {
        val techCategory = FeedSourceCategory(id = "tech", title = "Tech")
        val alphaSource = createFeedSource(id = "alpha-source", title = "Alpha Source", category = techCategory)
        val betaSource = createFeedSource(id = "beta-source", title = "Beta Source", category = techCategory)

        insertFeedSources(databaseHelper, alphaSource, betaSource)
        advanceUntilIdle()

        val feedSources = viewModel.feedSourcesState.value.feedSourcesWithCategory.first().feedSources
        viewModel.reorderFeedSources(feedSources.reversed())

        val sourceTitles = viewModel.feedSourcesState.value.feedSourcesWithCategory.first().feedSources.map { it.title }
        assertEquals(listOf("Beta Source", "Alpha Source"), sourceTitles)
    }

    @Test
    fun `reorderFeedSources persists uncategorized feed source positions`() = runTest(testDispatcher) {
        val alphaSource = createFeedSource(id = "alpha-source", title = "Alpha Source")
        val betaSource = createFeedSource(id = "beta-source", title = "Beta Source")

        insertFeedSources(databaseHelper, alphaSource, betaSource)
        advanceUntilIdle()

        viewModel.reorderFeedSources(viewModel.feedSourcesState.value.feedSourcesWithoutCategory.reversed())
        advanceUntilIdle()

        assertEquals(0, databaseHelper.getFeedSource(betaSource.id)?.position)
        assertEquals(1, databaseHelper.getFeedSource(alphaSource.id)?.position)
    }

    @Test
    fun `reorderFeedSources only updates the reordered category subset`() = runTest(testDispatcher) {
        val techCategory = FeedSourceCategory(id = "tech", title = "Tech")
        val newsCategory = FeedSourceCategory(id = "news", title = "News")
        val techAlphaSource = createFeedSource(id = "tech-alpha-source", title = "Tech Alpha", category = techCategory)
        val techBetaSource = createFeedSource(id = "tech-beta-source", title = "Tech Beta", category = techCategory)
        val newsSource = createFeedSource(id = "news-source", title = "News Source", category = newsCategory)

        insertFeedSources(databaseHelper, techAlphaSource, techBetaSource, newsSource)
        advanceUntilIdle()

        val techSources = viewModel.feedSourcesState.value.feedSourcesWithCategory
            .first { it.categoryId == CategoryId("tech") }
            .feedSources
        viewModel.reorderFeedSources(techSources.reversed())
        advanceUntilIdle()

        assertEquals(0, databaseHelper.getFeedSource(techBetaSource.id)?.position)
        assertEquals(1, databaseHelper.getFeedSource(techAlphaSource.id)?.position)
        assertEquals(0, databaseHelper.getFeedSource(newsSource.id)?.position)
    }

    @Test
    fun `expandCategory toggles expanded state`() = runTest(testDispatcher) {
        val techCategory = FeedSourceCategory(id = "tech", title = "Tech")
        val techSource = createFeedSource(id = "tech-source", title = "Tech Source", category = techCategory)
        insertFeedSources(databaseHelper, techSource)

        advanceUntilIdle()

        viewModel.expandCategory(CategoryId("tech"))

        var state = viewModel.feedSourcesState.value
        assertTrue(state.feedSourcesWithCategory.first().isExpanded)

        viewModel.expandCategory(CategoryId("tech"))

        state = viewModel.feedSourcesState.value
        assertTrue(state.feedSourcesWithCategory.first().isExpanded.not())
    }

    @Test
    fun `expandCategory toggles uncategorized expanded state`() = runTest(testDispatcher) {
        val techCategory = FeedSourceCategory(id = "tech", title = "Tech")
        val uncategorizedSource = createFeedSource(id = "uncategorized-source", title = "Uncategorized Source")
        val techSource = createFeedSource(id = "tech-source", title = "Tech Source", category = techCategory)
        insertFeedSources(databaseHelper, uncategorizedSource, techSource)

        advanceUntilIdle()

        viewModel.expandCategory(null)

        var uncategorizedState = viewModel.feedSourcesState.value.feedSourcesWithCategory
            .first { it.categoryId == null }
        assertTrue(uncategorizedState.isExpanded)

        viewModel.expandCategory(null)

        uncategorizedState = viewModel.feedSourcesState.value.feedSourcesWithCategory
            .first { it.categoryId == null }
        assertTrue(uncategorizedState.isExpanded.not())
    }

    @Test
    fun `expanded category stays expanded across multiple feed source updates`() = runTest(testDispatcher) {
        val techCategory = FeedSourceCategory(id = "tech", title = "Tech")
        val newsCategory = FeedSourceCategory(id = "news", title = "News")
        val techSource = createFeedSource(id = "tech-source", title = "Tech Source", category = techCategory)
        val newsSource = createFeedSource(id = "news-source", title = "News Source", category = newsCategory)
        insertFeedSources(databaseHelper, techSource, newsSource)

        advanceUntilIdle()

        viewModel.expandCategory(CategoryId("tech"))
        assertTrue(
            viewModel.feedSourcesState.value.feedSourcesWithCategory
                .first { it.categoryId == CategoryId("tech") }
                .isExpanded,
        )

        insertFeedSources(
            createFeedSource(
                id = "tech-source-2",
                title = "Tech Source 2",
                category = techCategory,
            ),
        )
        advanceUntilIdle()

        assertTrue(
            viewModel.feedSourcesState.value.feedSourcesWithCategory
                .first { it.categoryId == CategoryId("tech") }
                .isExpanded,
        )

        insertFeedSources(
            createFeedSource(
                id = "news-source-2",
                title = "News Source 2",
                category = newsCategory,
            ),
        )
        advanceUntilIdle()

        assertTrue(
            viewModel.feedSourcesState.value.feedSourcesWithCategory
                .first { it.categoryId == CategoryId("tech") }
                .isExpanded,
        )
    }

    @Test
    fun `updateFeedName updates database and feed state`() = runTest(testDispatcher) {
        val feedSource = createFeedSource(id = "source-1", title = "Old Name")
        val feedItem = createFeedItem(id = "item-1", title = "Item Title", feedSource = feedSource)
        insertFeedSources(databaseHelper, feedSource)
        databaseHelper.insertFeedItems(listOf(feedItem), lastSyncTimestamp = 0)

        feedStateRepository.feedState.test {
            assertTrue(awaitItem().isEmpty())

            viewModel.updateFeedName(feedSource, "New Name")
            advanceUntilIdle()

            val updatedItems = awaitItem()
            assertEquals("New Name", updatedItems.first().feedSource.title)
        }
    }

    @Test
    fun `toggleFeedPin updates database preference`() = runTest(testDispatcher) {
        val feedSource = createFeedSource(id = "source-2", title = "Pinned Source")
        insertFeedSources(databaseHelper, feedSource)

        viewModel.toggleFeedPin(feedSource)
        advanceUntilIdle()

        val updatedSource = databaseHelper.getFeedSource(feedSource.id)
        assertEquals(true, updatedSource?.isPinned)
    }

    @Test
    fun `toggleFeedPin preserves the hide images preference`() = runTest(testDispatcher) {
        val feedSource = createFeedSource(id = "source-hide-images", title = "Hidden Images Source")
        insertFeedSources(databaseHelper, feedSource)
        databaseHelper.insertFeedSourcePreference(
            feedSourceId = feedSource.id,
            articleOpenMode = feedSource.articleOpenMode,
            isHidden = false,
            isPinned = false,
            isNotificationEnabled = false,
            isHideImagesEnabled = true,
        )

        val storedSource = requireNotNull(databaseHelper.getFeedSource(feedSource.id))
        viewModel.toggleFeedPin(storedSource)
        advanceUntilIdle()

        val updatedSource = databaseHelper.getFeedSource(feedSource.id)
        assertEquals(true, updatedSource?.isPinned)
        assertEquals(true, updatedSource?.isHideImagesEnabled)
    }

    @Test
    fun `deleteFeedSource removes it from database and state`() = runTest(testDispatcher) {
        val feedSource = createFeedSource(id = "source-3", title = "Delete Me")
        insertFeedSources(databaseHelper, feedSource)

        advanceUntilIdle()
        assertTrue(viewModel.feedSourcesState.value.isEmpty().not())

        viewModel.deleteFeedSource(feedSource)
        advanceUntilIdle()

        assertTrue(viewModel.feedSourcesState.value.isEmpty())
    }

    @Test
    fun `deleteAllFeedsInCategory removes all feeds in category`() = runTest(testDispatcher) {
        val techCategory = FeedSourceCategory(id = "tech", title = "Tech")
        val newsCategory = FeedSourceCategory(id = "news", title = "News")
        val techSource1 = createFeedSource(id = "tech-1", title = "Tech Source 1", category = techCategory)
        val techSource2 = createFeedSource(id = "tech-2", title = "Tech Source 2", category = techCategory)
        val newsSource = createFeedSource(id = "news-1", title = "News Source", category = newsCategory)

        insertFeedSources(databaseHelper, techSource1, techSource2, newsSource)
        advanceUntilIdle()

        val stateBefore = viewModel.feedSourcesState.value
        assertEquals(2, stateBefore.feedSourcesWithCategory.size)

        viewModel.deleteAllFeedsInCategory(listOf(techSource1, techSource2))
        advanceUntilIdle()

        val stateAfter = viewModel.feedSourcesState.value
        val remainingIds = stateAfter.feedSourcesWithCategory.flatMap { it.feedSources.map { fs -> fs.id } }
        assertEquals(listOf("news-1"), remainingIds)
    }

    @Test
    fun `updateCategoryName renames the category`() = runTest(testDispatcher) {
        val techCategory = FeedSourceCategory(id = "tech", title = "Tech")
        val techSource = createFeedSource(id = "tech-1", title = "Tech Source", category = techCategory)
        insertFeedSources(databaseHelper, techSource)
        advanceUntilIdle()

        viewModel.updateCategoryName(CategoryId("tech"), CategoryName("Technology"))
        advanceUntilIdle()

        assertEquals(listOf("Technology"), databaseHelper.getFeedSourceCategories().map { it.title })
        assertEquals(
            listOf("Technology"),
            viewModel.feedSourcesState.value.feedSourcesWithCategory.map { it.categoryName },
        )
    }

    @Test
    fun `deleteCategory moves its feeds to uncategorized`() = runTest(testDispatcher) {
        val techCategory = FeedSourceCategory(id = "tech", title = "Tech")
        val techSource = createFeedSource(id = "tech-1", title = "Tech Source", category = techCategory)
        insertFeedSources(databaseHelper, techSource)
        advanceUntilIdle()

        viewModel.deleteCategory(CategoryId("tech"))
        advanceUntilIdle()

        assertTrue(databaseHelper.getFeedSourceCategories().isEmpty())
        val state = viewModel.feedSourcesState.value
        assertEquals(listOf("tech-1"), state.feedSourcesWithoutCategory.map { it.id })
        assertTrue(state.feedSourcesWithCategory.isEmpty())
    }

    @Test
    fun `validateCategoryName rejects blank and duplicate names`() = runTest(testDispatcher) {
        val techCategory = FeedSourceCategory(id = "tech", title = "Tech")
        val newsCategory = FeedSourceCategory(id = "news", title = "News")
        insertFeedSources(
            databaseHelper,
            createFeedSource(id = "tech-1", title = "Tech Source", category = techCategory),
            createFeedSource(id = "news-1", title = "News Source", category = newsCategory),
        )
        advanceUntilIdle()

        assertEquals(
            CategoryNameValidationResult.BLANK,
            viewModel.validateCategoryName(CategoryId("tech"), CategoryName("  ")),
        )
        assertEquals(
            CategoryNameValidationResult.DUPLICATE,
            viewModel.validateCategoryName(CategoryId("tech"), CategoryName(" news ")),
        )
        assertEquals(
            CategoryNameValidationResult.VALID,
            viewModel.validateCategoryName(CategoryId("tech"), CategoryName("tech")),
        )
        assertEquals(
            CategoryNameValidationResult.VALID,
            viewModel.validateCategoryName(CategoryId("tech"), CategoryName("Science")),
        )
    }

    @Test
    fun `validateCategoryName rejects the name of a category without feeds`() = runTest(testDispatcher) {
        val techCategory = FeedSourceCategory(id = "tech", title = "Tech")
        insertFeedSources(
            databaseHelper,
            createFeedSource(id = "tech-1", title = "Tech Source", category = techCategory),
        )
        databaseHelper.insertCategories(listOf(FeedSourceCategory(id = "empty", title = "Empty")))
        advanceUntilIdle()

        assertEquals(
            CategoryNameValidationResult.DUPLICATE,
            viewModel.validateCategoryName(CategoryId("tech"), CategoryName("empty")),
        )
    }

    @Test
    fun `deleteFeedSource emits loading state`() = runTest(testDispatcher) {
        val feedSource = createFeedSource(id = "source-1", title = "Source 1")
        insertFeedSources(databaseHelper, feedSource)
        advanceUntilIdle()

        viewModel.feedOperationState.test {
            awaitItem()
            viewModel.deleteFeedSource(feedSource)
            assertEquals(FeedOperation.Deleting, awaitItem())
            assertEquals(FeedOperation.None, awaitItem())
        }
    }

    @Test
    fun `deleteAllFeedsInCategory emits loading state`() = runTest(testDispatcher) {
        val techCategory = FeedSourceCategory(id = "tech", title = "Tech")
        val source1 = createFeedSource(id = "source-1", title = "Source 1", category = techCategory)
        val source2 = createFeedSource(id = "source-2", title = "Source 2", category = techCategory)
        insertFeedSources(databaseHelper, source1, source2)
        advanceUntilIdle()

        viewModel.feedOperationState.test {
            awaitItem()
            viewModel.deleteAllFeedsInCategory(listOf(source1, source2))
            assertEquals(FeedOperation.Deleting, awaitItem())
            assertEquals(FeedOperation.None, awaitItem())
        }
    }

    @Test
    fun `errorState emits mapped errors`() = runTest(testDispatcher) {
        viewModel.errorState.test {
            val dbJob = launch {
                feedStateRepository.emitErrorState(DatabaseError(DatabaseErrorCode.FeedRetrievalFailed))
            }
            advanceUntilIdle()
            assertEquals(UIErrorState.DatabaseError(errorCode = DatabaseErrorCode.FeedRetrievalFailed), awaitItem())
            dbJob.cancel()

            val syncJob = launch {
                feedStateRepository.emitErrorState(SyncError(FeedSyncError.DeleteFeedSourceFailed))
            }
            advanceUntilIdle()
            assertEquals(UIErrorState.SyncError(errorCode = FeedSyncError.DeleteFeedSourceFailed), awaitItem())
            syncJob.cancel()

            val deleteJob = launch {
                feedStateRepository.emitErrorState(DeleteFeedSourceError())
            }
            advanceUntilIdle()
            assertEquals(UIErrorState.DeleteFeedSourceError, awaitItem())
            deleteJob.cancel()
        }
    }

    private suspend fun insertFeedSources(databaseHelper: DatabaseHelper, vararg sources: FeedSource) {
        val categories = sources.mapNotNull { it.category }.distinctBy { it.id }
        if (categories.isNotEmpty()) {
            databaseHelper.insertCategories(categories)
        }
        insertFeedSources(*sources)
    }

    private suspend fun insertFeedSources(vararg sources: FeedSource) {
        databaseHelper.insertFeedSource(
            sources.map { source ->
                ParsedFeedSource(
                    id = source.id,
                    url = source.url,
                    title = source.title,
                    category = source.category,
                    logoUrl = source.logoUrl,
                    websiteUrl = source.websiteUrl,
                )
            },
        )
    }

    private fun createFeedSource(
        id: String,
        title: String,
        category: FeedSourceCategory? = null,
    ) = FeedSourceGenerator.feedSource(
        id = id,
        url = "https://example.com/$id/feed.xml",
        title = title,
        category = category,
        lastSyncTimestamp = null,
        fetchFailed = false,
        isHiddenFromTimeline = false,
        isPinned = false,
        isNotificationEnabled = false,
    )

    private fun createFeedItem(
        id: String,
        title: String,
        feedSource: FeedSource,
    ) = FeedItemGenerator.unreadFeedItem(
        id = id,
        url = "https://example.com/articles/$id",
        title = title,
        subtitle = null,
        content = null,
        imageUrl = null,
        feedSource = feedSource,
        pubDateMillis = 1000,
        dateString = null,
        commentsUrl = null,
        isBookmarked = false,
    )
}

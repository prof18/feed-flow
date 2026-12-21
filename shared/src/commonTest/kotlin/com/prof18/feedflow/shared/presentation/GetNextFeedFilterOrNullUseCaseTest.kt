package com.prof18.feedflow.shared.presentation

import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.FeedSourceCategory
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.shared.data.SettingsRepository
import com.prof18.feedflow.shared.test.KoinTestBase
import com.prof18.feedflow.shared.test.generators.CategoryGenerator
import com.prof18.feedflow.shared.test.generators.FeedItemGenerator
import com.prof18.feedflow.shared.test.generators.FeedSourceGenerator
import com.prof18.feedflow.shared.test.insertFeedSourceWithCategory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.koin.test.inject
import kotlin.getValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class GetNextFeedFilterOrNullUseCaseTest : KoinTestBase() {

    private val subject: GetNextFeedFilterOrNullUseCase by inject()
    private val databaseHelper: DatabaseHelper by inject()
    private val settingsRepository: SettingsRepository by inject()

    @Test
    fun `should propose next feed source with unread items`() = runTest {
        val unreadSourceId = "unread_source_id"
        val currentSourceId = "current_source_id"

        val currentFilterSource = createFeedSource(
            id = currentSourceId,
            category = CategoryGenerator.category(id = "category_id"),
        )

        val unreadFilterSource = createFeedSource(
            id = unreadSourceId,
            category = CategoryGenerator.category(id = "category_id"),
        )

        databaseHelper.insertFeedSourceWithCategory(unreadFilterSource)
        databaseHelper.insertFeedSourceWithCategory(currentFilterSource)
        val items = listOf(
            generateFeedItem(
                id = "feed_id1",
                feedSource = unreadFilterSource,
                read = false,
            ),
            generateFeedItem(
                id = "feed_id2",
                feedSource = unreadFilterSource,
                read = false,
            ),
            generateFeedItem(
                id = "feed_id3",
                feedSource = currentFilterSource,
                read = false,
            ),
            generateFeedItem(
                id = "feed_id4",
                feedSource = currentFilterSource,
                read = false,
            ),
        )
        databaseHelper.insertFeedItems(items, 0)
        databaseHelper.markAsRead(items.filter { it.isRead }.map { FeedItemId(it.id) })

        val result: FeedFilter? = subject(flowOf(FeedFilter.Source(currentFilterSource))).first()

        assertIs<FeedFilter.Source>(result, "Should return a source")
        assertEquals(result.feedSource.id, unreadSourceId, "Should return next unread source")
    }

    @Test
    fun `should return null if next feed has no unread items`() = runTest {
        val readSourceId = "read_source_id"
        val currentSourceId = "current_source_id"

        val currentFilterSource = createFeedSource(
            id = currentSourceId,
            category = CategoryGenerator.category(id = "category_id"),
        )

        val readFilterSource = createFeedSource(
            id = readSourceId,
            category = CategoryGenerator.category(id = "category_id"),
        )

        databaseHelper.insertFeedSourceWithCategory(currentFilterSource)
        databaseHelper.insertFeedSourceWithCategory(readFilterSource)
        val items = listOf(
            generateFeedItem(
                id = "feed_id1",
                feedSource = readFilterSource,
                read = true,
            ),
            generateFeedItem(
                id = "feed_id2",
                feedSource = readFilterSource,
                read = true,
            ),
            generateFeedItem(
                id = "feed_id3",
                feedSource = currentFilterSource,
                read = false,
            ),
            generateFeedItem(
                id = "feed_id4",
                feedSource = currentFilterSource,
                read = false,
            ),
        )

        databaseHelper.insertFeedItems(items, 0)
        databaseHelper.markAsRead(items.filter { it.isRead }.map { FeedItemId(it.id) })

        val result: FeedFilter? = subject(flowOf(FeedFilter.Source(currentFilterSource))).first()
        assertNull(result, "Should return no feed")
    }

    @Test
    fun `should propose next category with unread items`() = runTest {
        val unreadSourceId = "unread_source_id"
        val currentSourceId = "current_source_id"

        val currentCategory = CategoryGenerator.category(
            id = "current_category",
            title = "current_category",
        )
        val unreadCategory = CategoryGenerator.category(
            id = "unread_category",
            title = "unread_category",
        )

        val currentFilterSource = createFeedSource(
            id = currentSourceId,
            category = currentCategory,
        )

        val unreadFilterSource = createFeedSource(
            id = unreadSourceId,
            category = unreadCategory,
        )

        databaseHelper.insertFeedSourceWithCategory(unreadFilterSource)
        databaseHelper.insertFeedSourceWithCategory(currentFilterSource)
        val items = listOf(
            generateFeedItem(
                id = "feed_id1",
                feedSource = unreadFilterSource,
                read = false,
            ),
            generateFeedItem(
                id = "feed_id2",
                feedSource = unreadFilterSource,
                read = false,
            ),
            generateFeedItem(
                id = "feed_id3",
                feedSource = currentFilterSource,
                read = false,
            ),
            generateFeedItem(
                id = "feed_id4",
                feedSource = currentFilterSource,
                read = false,
            ),
        )
        databaseHelper.insertFeedItems(items, 0)
        databaseHelper.markAsRead(items.filter { it.isRead }.map { FeedItemId(it.id) })

        val result: FeedFilter? = subject(flowOf(FeedFilter.Category(currentCategory))).first()

        assertIs<FeedFilter.Category>(result, "Should return a category")
        assertEquals(result.feedCategory, unreadCategory, "Should return next unread category")
    }

    @Test
    fun `should return null if next category has no unread items`() = runTest {
        val readSourceId = "read_source_id"
        val currentSourceId = "current_source_id"

        val currentCategory = CategoryGenerator.category(
            id = "current_category",
            title = "current_category",
        )
        val readCategory = CategoryGenerator.category(
            id = "unread_category",
            title = "read_category",
        )

        val currentFilterSource = createFeedSource(
            id = currentSourceId,
            category = currentCategory,
        )

        val readFilterSource = createFeedSource(
            id = readSourceId,
            category = readCategory,
        )

        databaseHelper.insertFeedSourceWithCategory(currentFilterSource)
        databaseHelper.insertFeedSourceWithCategory(readFilterSource)
        val items = listOf(
            generateFeedItem(
                id = "feed_id1",
                feedSource = readFilterSource,
                read = true,
            ),
            generateFeedItem(
                id = "feed_id2",
                feedSource = readFilterSource,
                read = true,
            ),
            generateFeedItem(
                id = "feed_id3",
                feedSource = currentFilterSource,
                read = false,
            ),
            generateFeedItem(
                id = "feed_id4",
                feedSource = currentFilterSource,
                read = false,
            ),
        )

        databaseHelper.insertFeedItems(items, 0)
        databaseHelper.markAsRead(items.filter { it.isRead }.map { FeedItemId(it.id) })

        val result: FeedFilter? = subject(flowOf(FeedFilter.Category(currentCategory))).first()
        assertNull(result, "Should return no category")
    }

    @Test
    fun `a category without unread articles proposes the next one below and not the one above`() = runTest {
        insertCategory(above, position = 0, unread = true)
        insertCategory(current, position = 1, unread = false)
        insertCategory(below, position = 2, unread = true)

        assertEquals("Below", nextAfter(FeedFilter.Category(current)))
    }

    @Test
    fun `the last category proposes nothing when only a category above has unread articles`() = runTest {
        insertCategory(above, position = 0, unread = true)
        insertCategory(current, position = 1, unread = false)

        assertNull(nextAfter(FeedFilter.Category(current)))
    }

    @Test
    fun `uncategorized is proposed at its place in the sidebar and leads to the category below it`() = runTest {
        insertCategory(above, position = 0, unread = true)
        insertCategory(category = null, position = 1, unread = true)
        insertCategory(below, position = 2, unread = true)

        assertEquals(UNCATEGORIZED, nextAfter(FeedFilter.Category(above)))
        assertEquals("Below", nextAfter(FeedFilter.Uncategorized))
    }

    @Test
    fun `a category without feeds proposes the next one below it also after a reorder`() = runTest {
        insertCategory(above, position = 0, unread = true)
        databaseHelper.insertCategories(listOf(current))
        insertCategory(below, position = 2, unread = true)
        databaseHelper.updateCategoryPositions(listOf(current.id to 1))
        assertEquals("Below", nextAfter(FeedFilter.Category(current)))

        // The selected filter still holds the category as it was before the reorder.
        databaseHelper.updateCategoryPositions(listOf(below.id to 0, current.id to 1, above.id to 2))
        assertEquals("Above", nextAfter(FeedFilter.Category(current)))
    }

    @Test
    fun `categories at the same position follow the title without regard to case`() = runTest {
        val android = CategoryGenerator.category(id = "android", title = "android")
        val tech = CategoryGenerator.category(id = "tech", title = "Tech")
        insertCategory(android, position = 0, unread = true)
        insertCategory(tech, position = 0, unread = true)

        assertEquals("Tech", nextAfter(FeedFilter.Category(android)))
        assertNull(nextAfter(FeedFilter.Category(tech)))
    }

    @Test
    fun `a feed moved to another category while selected proposes the next feed of that category`() = runTest {
        insertCategory(above, position = 0, unread = true)
        insertCategory(below, position = 1, unread = true)
        val moved = createFeedSource(id = "a_moved", category = below)
        databaseHelper.insertFeedSourceWithCategory(moved)

        // The selected filter still holds the feed as it was in its old category.
        val selected = moved.copy(category = above)

        assertEquals("below_feed", nextAfter(FeedFilter.Source(selected)))
    }

    private val above = CategoryGenerator.category(id = "above", title = "Above")
    private val current = CategoryGenerator.category(id = "current", title = "Current")
    private val below = CategoryGenerator.category(id = "below", title = "Below")

    private suspend fun nextAfter(filter: FeedFilter): String? =
        when (val next = subject(flowOf(filter)).first()) {
            is FeedFilter.Category -> next.feedCategory.title
            is FeedFilter.Source -> next.feedSource.title
            FeedFilter.Uncategorized -> UNCATEGORIZED
            else -> null
        }

    /** Inserts a category, or the feeds without one when [category] is null, with one feed at that sidebar position. */
    private suspend fun insertCategory(category: FeedSourceCategory?, position: Int, unread: Boolean) {
        val feed = createFeedSource(id = "${category?.id ?: "uncategorized"}_feed", category = category)
        databaseHelper.insertFeedSourceWithCategory(feed)
        if (category == null) {
            settingsRepository.setUncategorizedPosition(position)
        } else {
            databaseHelper.updateCategoryPositions(listOf(category.id to position))
        }
        val item = generateFeedItem(id = "${feed.id}_article", feedSource = feed, read = !unread)
        databaseHelper.insertFeedItems(listOf(item), 0)
        if (!unread) databaseHelper.markAsRead(listOf(FeedItemId(item.id)))
    }

    fun generateFeedItem(id: String, feedSource: FeedSource, read: Boolean) =
        FeedItemGenerator.feedItem(id = id, title = id, feedSource = feedSource, isRead = read)

    private fun createFeedSource(
        id: String,
        category: FeedSourceCategory?,
    ): FeedSource = FeedSourceGenerator.feedSource(
        id = id,
        title = id,
        category = category,
    )

    private companion object {
        const val UNCATEGORIZED = "uncategorized filter"
    }
}

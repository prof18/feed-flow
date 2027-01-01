package com.prof18.feedflow.database

import app.cash.sqldelight.Transacter
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import co.touchlab.kermit.Logger
import com.prof18.feedflow.core.model.ArticleOpenMode
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedItem
import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.ParsedFeedSource
import com.prof18.feedflow.core.utils.ExpiringSuspensionGuard
import com.prof18.feedflow.core.utils.LiveQueryGate
import com.prof18.feedflow.db.FeedFlowDB
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.runBlocking
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DatabaseHelperOldArticlesCleanupTest {

    private var isExpired: () -> Boolean = { false }
    private val worker = InlineDispatcher()

    @Test
    fun `clearing a large backlog spreads the deletes over short transactions`() = withHelper { helper, driver ->
        helper.updateBookmarkStatus(FeedItemId(BOOKMARKED_ID), isBookmarked = true)

        helper.deleteOldFeedItems(timeThreshold = THRESHOLD, feedFilter = FeedFilter.Timeline)

        assertEquals(setOf(BOOKMARKED_ID), helper.articleIds())
        assertEquals(ARTICLE_COUNT - 1L, driver.deletedPerTransaction.sum())
        val longest = driver.deletedPerTransaction.max()
        assertTrue(longest <= 200, "One transaction deleted $longest articles")
    }

    @Test
    fun `a cleanup that fails partway reports only the articles it deleted`() = withHelper { helper, driver ->
        val before = helper.articleIds()
        driver.failDeletesAfterTransactions = 1

        val deleted = helper.deleteOldFeedItems(timeThreshold = THRESHOLD, feedFilter = FeedFilter.Timeline)

        assertEquals(200, deleted.size)
        assertEquals(before - helper.articleIds(), deleted.map { it.id }.toSet())
    }

    @Test
    fun `a cleanup stops when the background time runs out and the next one deletes the rest`() =
        withHelper { helper, driver ->
            isExpired = { driver.deletedPerTransaction.sum() > 0 }

            val first = helper.deleteOldFeedItems(timeThreshold = THRESHOLD, feedFilter = FeedFilter.Timeline)

            assertEquals(200, first.size)
            assertEquals(ARTICLE_COUNT - 200, helper.articleIds().size)

            isExpired = { false }
            helper.deleteOldFeedItems(timeThreshold = THRESHOLD, feedFilter = FeedFilter.Timeline)
            assertEquals(emptySet(), helper.articleIds())
        }

    @Test
    fun `a cleanup deletes nothing when the background time runs out while the delete waits`() =
        withHelper { helper, driver ->
            worker.onDispatch = { if (driver.hasReadPage) isExpired = { true } }

            val deleted = helper.deleteOldFeedItems(timeThreshold = THRESHOLD, feedFilter = FeedFilter.Timeline)

            assertEquals(emptyList(), deleted)
            assertEquals(ARTICLE_COUNT, helper.articleIds().size)
        }

    private suspend fun DatabaseHelper.articleIds(): Set<String> =
        getAllFeedItemFlagsForCloud().map { it.id }.toSet()

    private fun withHelper(block: suspend (DatabaseHelper, DeleteCountingDriver) -> Unit) {
        val guard = ExpiringSuspensionGuard { _, step -> step { isExpired() } }
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).use { jdbc ->
            FeedFlowDB.Schema.create(jdbc)
            val driver = DeleteCountingDriver(jdbc)
            val helper = DatabaseHelper(driver, worker, Logger, LiveQueryGate(), guard)
            runBlocking {
                helper.insertFeedSource(listOf(parsedSource))
                helper.insertFeedItems((1..ARTICLE_COUNT).map { item("item-$it") }, lastSyncTimestamp = 0)
                block(helper, driver)
            }
        }
    }

    private class InlineDispatcher : CoroutineDispatcher() {
        var onDispatch: () -> Unit = {}

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            onDispatch()
            block.run()
        }
    }

    private class DeleteCountingDriver(private val delegate: SqlDriver) : SqlDriver by delegate {
        val deletedPerTransaction = mutableListOf<Long>()
        var failDeletesAfterTransactions = Int.MAX_VALUE
        var hasReadPage = false

        override fun <R> executeQuery(
            identifier: Int?,
            sql: String,
            mapper: (SqlCursor) -> QueryResult<R>,
            parameters: Int,
            binders: (SqlPreparedStatement.() -> Unit)?,
        ): QueryResult<R> {
            if ("LIMIT" in sql) hasReadPage = true
            return delegate.executeQuery(identifier, sql, mapper, parameters, binders)
        }

        override fun newTransaction(): QueryResult<Transacter.Transaction> {
            deletedPerTransaction += 0
            return delegate.newTransaction()
        }

        override fun execute(
            identifier: Int?,
            sql: String,
            parameters: Int,
            binders: (SqlPreparedStatement.() -> Unit)?,
        ): QueryResult<Long> {
            val isArticleDelete = sql.startsWith("DELETE FROM feed_item\n")
            if (isArticleDelete) {
                check(deletedPerTransaction.count { it > 0 } < failDeletesAfterTransactions) { "disk I/O error" }
            }
            val result = delegate.execute(identifier, sql, parameters, binders)
            if (isArticleDelete) {
                deletedPerTransaction[deletedPerTransaction.lastIndex] += result.value
            }
            return result
        }
    }

    private val parsedSource = ParsedFeedSource(
        id = SOURCE_ID,
        url = "https://fixture.test/rss",
        title = "Source",
        category = null,
        logoUrl = null,
        websiteUrl = null,
    )

    // Every article shares one date, so a page boundary always falls between equal dates.
    private fun item(id: String) = FeedItem(
        id = id,
        url = "https://fixture.test/$id",
        title = "Item",
        subtitle = null,
        content = null,
        imageUrl = null,
        feedSource = FeedSource(
            id = SOURCE_ID,
            url = "https://fixture.test/rss",
            title = "Source",
            category = null,
            lastSyncTimestamp = null,
            logoUrl = null,
            websiteUrl = null,
            fetchFailed = false,
            articleOpenMode = ArticleOpenMode.DEFAULT,
            isHiddenFromTimeline = false,
            isPinned = false,
            isNotificationEnabled = false,
            isHideImagesEnabled = false,
        ),
        pubDateMillis = THRESHOLD - 1,
        isRead = false,
        dateString = null,
        commentsUrl = null,
        isBookmarked = false,
    )

    private companion object {
        const val SOURCE_ID = "source"
        const val BOOKMARKED_ID = "item-250"
        const val ARTICLE_COUNT = 450
        const val THRESHOLD = 1_000L
    }
}

package com.prof18.feedflow.database

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import co.touchlab.kermit.Logger
import com.prof18.feedflow.core.model.ArticleOpenMode
import com.prof18.feedflow.core.model.FeedItem
import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.ParsedFeedSource
import com.prof18.feedflow.core.utils.LiveQueryGate
import com.prof18.feedflow.db.FeedFlowDB
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DatabaseHelperFeedSourceCleanupTest {

    @Test
    fun `removing unsubscribed feeds never scans the whole article table`() = withHelper { helper, driver ->
        driver.recordPlans = true
        helper.deleteFeedSourceExcept(listOf(KEPT_ID))
        driver.recordPlans = false

        val fullScans = driver.plans.filter { it.startsWith("SCAN feed_item") }
        assertTrue(fullScans.isEmpty(), "Full feed_item scans: $fullScans")
    }

    @Test
    fun `removing unsubscribed feeds deletes their articles and pending read actions only`() =
        withHelper { helper, driver ->
            helper.deleteFeedSourceExcept(listOf(KEPT_ID))

            assertEquals(listOf(KEPT_ID), helper.getFeedSources().map { it.id })
            assertEquals(listOf(KEPT_ID), driver.itemSourceIds())
            assertEquals(listOf("$KEPT_ID-item"), helper.getReadStatusPendingActions(ACCOUNT).map { it.feed_item_id })
        }

    @Test
    fun `a sync with no removed feeds keeps every article`() = withHelper { helper, driver ->
        helper.deleteFeedSourceExcept(listOf(KEPT_ID, REMOVED_ID))

        assertEquals(listOf(KEPT_ID, REMOVED_ID), driver.itemSourceIds())
        assertEquals(2, helper.countReadStatusPendingActions())
    }

    @Test
    fun `removing more feeds than one batch deletes every removed article`() = withHelper { helper, driver ->
        val manyIds = (1..1_200).map { "many-$it" }
        helper.insertFeedSource(manyIds.map(::parsedSource))
        helper.insertFeedItems(manyIds.map(::item), lastSyncTimestamp = 0)

        helper.deleteFeedSourceExcept(listOf(KEPT_ID))

        assertEquals(listOf(KEPT_ID), driver.itemSourceIds())
    }

    private fun withHelper(block: suspend (DatabaseHelper, PlanRecordingDriver) -> Unit) {
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).use { jdbc ->
            FeedFlowDB.Schema.create(jdbc)
            val driver = PlanRecordingDriver(jdbc)
            val helper = DatabaseHelper(driver, Dispatchers.Unconfined, Logger, LiveQueryGate())
            runBlocking {
                helper.insertFeedSource(listOf(parsedSource(KEPT_ID), parsedSource(REMOVED_ID)))
                helper.insertFeedItems(listOf(item(KEPT_ID), item(REMOVED_ID)), lastSyncTimestamp = 0)
                helper.upsertReadStatusPendingActions(
                    feedItemIds = listOf(FeedItemId("$KEPT_ID-item"), FeedItemId("$REMOVED_ID-item")),
                    isRead = true,
                    syncAccount = ACCOUNT,
                )
                block(helper, driver)
            }
        }
    }

    private class PlanRecordingDriver(private val delegate: SqlDriver) : SqlDriver by delegate {
        var recordPlans = false
        val plans = mutableListOf<String>()

        override fun execute(
            identifier: Int?,
            sql: String,
            parameters: Int,
            binders: (SqlPreparedStatement.() -> Unit)?,
        ): QueryResult<Long> {
            recordPlan(sql, parameters, binders)
            return delegate.execute(identifier, sql, parameters, binders)
        }

        override fun <R> executeQuery(
            identifier: Int?,
            sql: String,
            mapper: (SqlCursor) -> QueryResult<R>,
            parameters: Int,
            binders: (SqlPreparedStatement.() -> Unit)?,
        ): QueryResult<R> {
            recordPlan(sql, parameters, binders)
            return delegate.executeQuery(identifier, sql, mapper, parameters, binders)
        }

        fun itemSourceIds(): List<String> = delegate.executeQuery(
            identifier = null,
            sql = "SELECT feed_source_id FROM feed_item ORDER BY feed_source_id",
            mapper = { cursor ->
                QueryResult.Value(buildList { while (cursor.next().value) add(cursor.getString(0).orEmpty()) })
            },
            parameters = 0,
        ).value

        private fun recordPlan(sql: String, parameters: Int, binders: (SqlPreparedStatement.() -> Unit)?) {
            if (!recordPlans) return
            plans += delegate.executeQuery(
                identifier = null,
                sql = "EXPLAIN QUERY PLAN $sql",
                mapper = { cursor ->
                    QueryResult.Value(buildList { while (cursor.next().value) add(cursor.getString(3).orEmpty()) })
                },
                parameters = parameters,
                binders = binders,
            ).value
        }
    }

    private fun parsedSource(id: String) = ParsedFeedSource(
        id = id,
        url = "https://fixture.test/$id/rss",
        title = id,
        category = null,
        logoUrl = null,
        websiteUrl = null,
    )

    private fun item(sourceId: String) = FeedItem(
        id = "$sourceId-item",
        url = "https://fixture.test/$sourceId/post",
        title = "Item",
        subtitle = null,
        content = null,
        imageUrl = null,
        feedSource = FeedSource(
            id = sourceId,
            url = "https://fixture.test/$sourceId/rss",
            title = sourceId,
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
        pubDateMillis = null,
        isRead = false,
        dateString = null,
        commentsUrl = null,
        isBookmarked = false,
    )

    private companion object {
        const val KEPT_ID = "kept"
        const val REMOVED_ID = "removed"
        const val ACCOUNT = "greader"
    }
}

package com.prof18.feedflow.database

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import co.touchlab.kermit.Logger
import com.prof18.feedflow.core.model.ArticleOpenMode
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedItem
import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.model.FeedOrder
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.ParsedFeedSource
import com.prof18.feedflow.core.utils.LiveQueryGate
import com.prof18.feedflow.db.FeedFlowDB
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.sqlite.SQLiteErrorCode
import org.sqlite.SQLiteException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DatabaseHelperSyncStatusTest {

    @Test
    fun `an article saved as read and bookmarked keeps both and is never announced`() = withHelper { helper, _ ->
        helper.updateNotificationEnabledStatus(SOURCE_ID, true)

        helper.insertFeedItems(listOf(item("a", isRead = true, isBookmarked = true)), SYNC_TIMESTAMP)

        assertEquals(mapOf("a" to State(isRead = true, isBookmarked = true)), helper.states())
        helper.updateReadStatus(FeedItemId("a"), isRead = false)
        assertTrue(helper.getArticlesToNotify().isEmpty())
    }

    @Test
    fun `an article with a pending read stays read when the server still lists it as unread`() =
        withHelper { helper, _ ->
            helper.insertFeedItems(listOf(item("a"), item("b")), SYNC_TIMESTAMP)
            helper.updateReadStatus(listOf(FeedItemId("a"), FeedItemId("b")), isRead = true)
            helper.upsertReadStatusPendingActions(listOf(FeedItemId("a")), isRead = true, syncAccount = "FRESH_RSS")

            helper.updateFeedItemReadStatus(listOf("a", "b"))

            assertEquals(mapOf("a" to true, "b" to false), helper.states().mapValues { it.value.isRead })
        }

    @Test
    fun `an incomplete list sets the listed articles and leaves the others alone`() = withHelper { helper, _ ->
        helper.insertFeedItems(
            listOf(
                item("listed", isRead = true),
                item("unlisted", isBookmarked = true),
            ),
            SYNC_TIMESTAMP,
        )

        helper.updateFeedItemReadStatus(listOf("listed"), isComplete = false)
        helper.updateFeedItemBookmarkStatus(listOf("listed"), isComplete = false)

        assertEquals(
            mapOf(
                "listed" to State(isRead = false, isBookmarked = true),
                "unlisted" to State(isRead = false, isBookmarked = true),
            ),
            helper.states(),
        )
    }

    @Test
    fun `protected articles keep their state whatever the lists say`() = withHelper { helper, _ ->
        helper.insertFeedItems(
            listOf(
                item("read", isRead = true),
                item("bookmarked", isBookmarked = true),
                item("plain", isBookmarked = true),
            ),
            SYNC_TIMESTAMP,
        )

        val protectedIds = setOf("read", "bookmarked")
        helper.updateFeedItemReadStatus(listOf("read"), protectedIds = protectedIds)
        helper.updateFeedItemBookmarkStatus(listOf("read"), protectedIds = protectedIds)

        assertEquals(
            mapOf(
                "read" to State(isRead = true, isBookmarked = false),
                "bookmarked" to State(isRead = false, isBookmarked = true),
                "plain" to State(isRead = true, isBookmarked = false),
            ),
            helper.states(),
        )
    }

    @Test
    fun `a deleted article comes back only when it arrives bookmarked`() = withHelper { helper, _ ->
        helper.insertFeedItems(listOf(item("a"), item("b")), SYNC_TIMESTAMP)
        helper.deleteOldFeedItems(timeThreshold = PUB_DATE + 1, feedFilter = FeedFilter.Timeline)
        assertTrue(helper.states().isEmpty())

        helper.insertFeedItems(listOf(item("a"), item("b", isBookmarked = true)), SYNC_TIMESTAMP)

        assertEquals(setOf("b"), helper.states().keys)
    }

    @Test
    fun `saving articles without a sync timestamp leaves the feed as never synced`() = withHelper { helper, _ ->
        helper.insertFeedItems(listOf(item("a")), lastSyncTimestamp = null)

        assertEquals(setOf("a"), helper.states().keys)
        assertNull(helper.getFeedSource(SOURCE_ID)?.lastSyncTimestamp)
    }

    @Test
    fun `a failed read status write reaches the caller`() = withHelper { helper, driver ->
        helper.insertFeedItems(listOf(item("a")), SYNC_TIMESTAMP)
        driver.failOn = { sql -> "UPDATE feed_item" in sql }

        assertFailsWith<DatabaseTransactionException> { helper.updateFeedItemReadStatus(emptyList()) }
    }

    private data class State(val isRead: Boolean, val isBookmarked: Boolean)

    private suspend fun DatabaseHelper.states(): Map<String, State> = getFeedItems(
        feedFilter = FeedFilter.Timeline,
        pageSize = 100,
        showReadItems = true,
        sortOrder = FeedOrder.NEWEST_FIRST,
    ).associate { it.url_hash to State(isRead = it.is_read, isBookmarked = it.is_bookmarked) }

    private fun withHelper(block: suspend (DatabaseHelper, FailingDriver) -> Unit) {
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).use { jdbc ->
            FeedFlowDB.Schema.create(jdbc)
            val driver = FailingDriver(jdbc)
            val helper = DatabaseHelper(driver, Dispatchers.Unconfined, Logger, LiveQueryGate())
            runBlocking {
                helper.insertFeedSource(
                    listOf(
                        ParsedFeedSource(
                            id = SOURCE_ID,
                            url = SOURCE_URL,
                            title = "Title",
                            category = null,
                            logoUrl = null,
                            websiteUrl = null,
                        ),
                    ),
                )
                block(helper, driver)
            }
        }
    }

    private class FailingDriver(private val delegate: SqlDriver) : SqlDriver by delegate {
        var failOn: (String) -> Boolean = { false }

        override fun execute(
            identifier: Int?,
            sql: String,
            parameters: Int,
            binders: (SqlPreparedStatement.() -> Unit)?,
        ): QueryResult<Long> {
            if (failOn(sql)) throw SQLiteException("busy", SQLiteErrorCode.SQLITE_BUSY)
            return delegate.execute(identifier, sql, parameters, binders)
        }
    }

    private fun item(id: String, isRead: Boolean = false, isBookmarked: Boolean = false) = FeedItem(
        id = id,
        url = "https://fixture.test/post/$id",
        title = id,
        subtitle = null,
        content = null,
        imageUrl = null,
        feedSource = FeedSource(
            id = SOURCE_ID,
            url = SOURCE_URL,
            title = "Title",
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
        pubDateMillis = PUB_DATE,
        isRead = isRead,
        dateString = null,
        commentsUrl = null,
        isBookmarked = isBookmarked,
    )

    private companion object {
        const val SOURCE_ID = "source-1"
        const val SOURCE_URL = "https://fixture.test/rss"
        const val SYNC_TIMESTAMP = 1_000L
        const val PUB_DATE = 500L
    }
}

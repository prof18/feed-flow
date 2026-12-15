package com.prof18.feedflow.shared.domain.feed

import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.feedsync.greader.di.getGReaderTestModule
import com.prof18.feedflow.feedsync.networkcore.NetworkSettings
import com.prof18.feedflow.feedsync.test.greader.configureBazquxMocks
import com.prof18.feedflow.feedsync.test.greader.createMockGReaderHttpClient
import com.prof18.feedflow.shared.test.KoinTestBase
import com.prof18.feedflow.shared.test.TestDispatcherProvider.testDispatcher
import com.prof18.feedflow.shared.test.buildFeedItem
import com.prof18.feedflow.shared.test.generators.FeedSourceGenerator
import com.prof18.feedflow.shared.test.insertFeedSourceWithCategory
import com.prof18.feedflow.shared.test.koin.TestModules
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.request.forms.FormDataContent
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.koin.core.module.Module
import org.koin.test.inject
import kotlin.test.Test
import kotlin.test.assertEquals

class FeedActionsRepositoryBazquxTest : KoinTestBase() {

    private val feedActionsRepository: FeedActionsRepository by inject()
    private val databaseHelper: DatabaseHelper by inject()

    private val bazquxHttpClient = createMockGReaderHttpClient(
        provider = SyncAccounts.BAZQUX,
        baseURL = "https://bazqux.com/",
        configure = { configureBazquxMocks() },
    )

    override fun getTestModules(): List<Module> =
        TestModules.createTestModules() + getGReaderTestModule(bazquxHttpClient)

    @Test
    fun `marking as read and bookmarking send Bazqux the long form item ids`() = runTest(testDispatcher) {
        val settings: NetworkSettings = getKoin().get()
        settings.setSyncAccountType(SyncAccounts.BAZQUX)
        settings.setSyncUsername("testuser")
        settings.setSyncPwd("test-auth-token")
        settings.setSyncUrl("https://bazqux.com")
        val feedSource = FeedSourceGenerator.feedSource(id = "source-1", title = "Test Feed")
        databaseHelper.insertFeedSourceWithCategory(feedSource)
        val feedItem = buildFeedItem("0006494daa10a1e3", "Article 1", 10000L, feedSource)
        databaseHelper.insertFeedItems(listOf(feedItem), lastSyncTimestamp = 0)

        feedActionsRepository.markAsRead(hashSetOf(FeedItemId(feedItem.id)))
        feedActionsRepository.updateBookmarkStatus(FeedItemId(feedItem.id), isBookmarked = true)
        advanceUntilIdle()

        val longFormId = "tag:google.com,2005:reader/item/0006494daa10a1e3"
        assertEquals(
            mapOf(
                "user/-/state/com.google/read" to listOf(longFormId),
                "user/-/state/com.google/starred" to listOf(longFormId),
            ),
            itemIdsByAddedTag(),
        )
    }

    private fun itemIdsByAddedTag(): Map<String, List<String>> =
        (bazquxHttpClient.engine as MockEngine).requestHistory
            .filter { it.url.encodedPath.endsWith("/edit-tag") }
            .map { (it.body as FormDataContent).formData }
            .associate { it["a"].orEmpty() to it.getAll("i").orEmpty() }
}

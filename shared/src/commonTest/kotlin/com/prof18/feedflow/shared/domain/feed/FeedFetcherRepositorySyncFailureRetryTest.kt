package com.prof18.feedflow.shared.domain.feed

import app.cash.turbine.test
import com.prof18.feedflow.core.model.ArticleOpenMode
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.feedsync.networkcore.NetworkSettings
import com.prof18.feedflow.feedsync.test.di.getFeedSyncTestModules
import com.prof18.feedflow.feedsync.test.greader.configureMinifluxMocksWithSyncFailure
import com.prof18.feedflow.shared.presentation.model.SyncError
import com.prof18.feedflow.shared.test.toParsedFeedSource
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import org.koin.core.module.Module
import org.koin.test.inject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

internal class FeedFetcherRepositoryServerErrorRetryTest : SyncFailureRetryTestBase(
    statusCode = HttpStatusCode.InternalServerError,
) {
    @Test
    fun `a server error during refresh can be retried`() = runTest(testDispatcher) {
        assertEquals(true, refreshAndAwaitSyncError().canRetryRefresh)
    }
}

internal class FeedFetcherRepositoryUnauthorizedRetryTest : SyncFailureRetryTestBase(
    statusCode = HttpStatusCode.Unauthorized,
) {
    @Test
    fun `rejected credentials during refresh cannot be retried`() = runTest(testDispatcher) {
        assertEquals(false, refreshAndAwaitSyncError().canRetryRefresh)
    }
}

internal abstract class SyncFailureRetryTestBase(
    private val statusCode: HttpStatusCode,
) : FeedFetcherRepositoryTestBase() {

    private val feedFetcherRepository: FeedFetcherRepository by inject()
    private val feedStateRepository: FeedStateRepository by inject()
    private val databaseHelper: DatabaseHelper by inject()

    override fun getTestModules(): List<Module> =
        super.getTestModules() + getFeedSyncTestModules(
            gReaderProvider = SyncAccounts.MINIFLUX,
            gReaderBaseURL = "https://miniflux.example.com/",
            gReaderConfig = {
                configureMinifluxMocksWithSyncFailure(statusCode)
            },
        )

    protected suspend fun refreshAndAwaitSyncError(): SyncError {
        val settings: NetworkSettings = getKoin().get()
        settings.setSyncAccountType(SyncAccounts.MINIFLUX)
        settings.setSyncUsername("testuser")
        settings.setSyncPwd("test-auth-token")
        settings.setSyncUrl("https://miniflux.example.com")
        databaseHelper.insertFeedSource(listOf(createFeedSource().toParsedFeedSource()))

        lateinit var error: SyncError
        feedStateRepository.errorState.test {
            feedFetcherRepository.fetchFeeds()
            error = assertIs<SyncError>(awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
        return error
    }

    private fun createFeedSource(): FeedSource = FeedSource(
        id = "feed/1",
        url = "https://www.20percent.berlin/feed",
        title = "20 Percent Berlin",
        category = null,
        lastSyncTimestamp = null,
        logoUrl = null,
        websiteUrl = "https://www.20percent.berlin/feed",
        fetchFailed = false,
        articleOpenMode = ArticleOpenMode.DEFAULT,
        isHiddenFromTimeline = false,
        isPinned = false,
        isNotificationEnabled = false,
        isHideImagesEnabled = false,
    )
}

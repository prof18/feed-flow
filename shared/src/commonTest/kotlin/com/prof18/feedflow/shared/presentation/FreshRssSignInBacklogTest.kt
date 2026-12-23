package com.prof18.feedflow.shared.presentation

import androidx.lifecycle.ViewModelStore
import com.prof18.feedflow.core.model.AccountConnectionUiState
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedOrder
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.feedsync.greader.di.getGReaderTestModule
import com.prof18.feedflow.feedsync.test.greader.FakeGReaderServer
import com.prof18.feedflow.feedsync.test.greader.FakeGReaderServer.Article
import com.prof18.feedflow.feedsync.test.greader.createFakeGReaderHttpClient
import com.prof18.feedflow.shared.domain.feed.FeedFetcherRepositoryTestBase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.koin.core.module.Module
import org.koin.test.inject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FreshRssSignInBacklogTest : FeedFetcherRepositoryTestBase() {

    private val databaseHelper: DatabaseHelper by inject()
    private val viewModel: FreshRssSyncViewModel by inject()

    private lateinit var server: FakeGReaderServer

    override fun getTestModules(): List<Module> {
        server = FakeGReaderServer()
        return super.getTestModules() +
            getGReaderTestModule(createFakeGReaderHttpClient(server, SERVER_URL, testDispatcher))
    }

    @Test
    fun `older articles keep arriving after the sign-in screen is closed`() = runTest(testDispatcher) {
        server.articles = (1L..1_500L).map { Article(id = it) }
        val screen = ViewModelStore().apply { put("sign-in", viewModel) }

        viewModel.login(username = "testuser", password = "testpassword", url = SERVER_URL)
        viewModel.uiState.first { it is AccountConnectionUiState.Linked }
        viewModel.loginLoading.first { !it }
        assertTrue(storedCount() < 1_500, "The sign-in screen waited for the whole backlog")
        screen.clear()
        advanceUntilIdle()

        assertEquals(1_500, storedCount())
    }

    private suspend fun storedCount(): Int = databaseHelper.getFeedItems(
        feedFilter = FeedFilter.Timeline,
        pageSize = 20_000,
        showReadItems = true,
        sortOrder = FeedOrder.NEWEST_FIRST,
    ).size

    private companion object {
        const val SERVER_URL = "https://freshrss.example.com/api/greader.php/"
    }
}

package com.prof18.feedflow.shared.domain.feedcategories

import com.prof18.feedflow.core.model.CategoryId
import com.prof18.feedflow.core.model.CategoryName
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.FeedSourceCategory
import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.feedsync.greader.di.getGReaderTestModule
import com.prof18.feedflow.feedsync.networkcore.NetworkSettings
import com.prof18.feedflow.feedsync.test.greader.configureFreshRssMocks
import com.prof18.feedflow.feedsync.test.greader.createMockGReaderHttpClient
import com.prof18.feedflow.shared.test.KoinTestBase
import com.prof18.feedflow.shared.test.TestDispatcherProvider.testDispatcher
import com.prof18.feedflow.shared.test.insertFeedSourceWithCategory
import com.prof18.feedflow.shared.test.koin.TestModules
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.request.forms.FormDataContent
import io.ktor.http.Parameters
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.koin.core.module.Module
import org.koin.test.inject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FeedCategoryRepositoryFreshRssTest : KoinTestBase() {

    private val feedCategoryRepository: FeedCategoryRepository by inject()
    private val databaseHelper: DatabaseHelper by inject()

    private val freshRssHttpClient = createMockGReaderHttpClient(
        provider = SyncAccounts.FRESH_RSS,
        baseURL = "https://freshrss.example.com/api/greader.php/",
        configure = { configureFreshRssMocks() },
    )

    override fun getTestModules(): List<Module> =
        TestModules.createTestModules() + getGReaderTestModule(freshRssHttpClient)

    fun setupFreshRssAccount() {
        val settings: NetworkSettings = getKoin().get()
        settings.setSyncAccountType(SyncAccounts.FRESH_RSS)
        settings.setSyncUsername("testuser")
        settings.setSyncPwd("testpassword")
        settings.setSyncUrl("https://freshrss.example.com/api/greader.php/")
    }

    @Test
    fun `deleting a category disables its tag on the server and removes it locally`() = runTest(testDispatcher) {
        setupFreshRssAccount()
        val category = FeedSourceCategory(id = "user/-/label/TestCategory", title = "TestCategory")
        databaseHelper.insertCategories(listOf(category))

        val feedSource = createFeedSource(
            id = "feed/242",
            title = "Test Feed",
            category = category,
        )
        databaseHelper.insertFeedSourceWithCategory(feedSource)
        advanceUntilIdle()

        feedCategoryRepository.deleteCategory(category.id)
        advanceUntilIdle()

        val deletedCategory = databaseHelper.getFeedSourceCategory(category.id)
        assertNull(deletedCategory)
        val disableTagRequests = postRequests("/disable-tag")
        assertEquals(listOf<String?>(category.id), disableTagRequests.map { it["s"] })
        assertTrue(postRequests("/subscription/edit").isEmpty(), "The server moves the feeds itself")
    }

    @Test
    fun `updateCategoryName should call gReaderRepository and update name`() = runTest(testDispatcher) {
        setupFreshRssAccount()
        val category = FeedSourceCategory(id = "user/-/label/TestCategory", title = "TestCategory")
        databaseHelper.insertCategories(listOf(category))
        advanceUntilIdle()

        val newName = CategoryName("UpdatedCategory")
        feedCategoryRepository.updateCategoryName(CategoryId(category.id), newName)
        advanceUntilIdle()

        val newCategoryId = "user/-/label/UpdatedCategory"
        val updatedCategory = databaseHelper.getFeedSourceCategory(newCategoryId)
        assertTrue(updatedCategory != null)
        assertEquals(updatedCategory.title, newName.name)
    }

    @Test
    fun `createCategory should create category with correct GReader ID format`() = runTest(testDispatcher) {
        setupFreshRssAccount()
        val categoryName = CategoryName("NewCategory")

        feedCategoryRepository.createCategory(categoryName)
        advanceUntilIdle()

        val expectedCategoryId = "user/-/label/${categoryName.name}"
        val createdCategory = databaseHelper.getFeedSourceCategory(expectedCategoryId)
        assertTrue(createdCategory != null)
        assertEquals(createdCategory.id, expectedCategoryId)
        assertEquals(createdCategory.title, categoryName.name)
    }

    private fun postRequests(path: String): List<Parameters> =
        (freshRssHttpClient.engine as MockEngine).requestHistory
            .filter { it.url.encodedPath.endsWith(path) }
            .map { (it.body as FormDataContent).formData }

    private fun createFeedSource(
        id: String,
        title: String,
        category: FeedSourceCategory? = null,
    ): FeedSource = FeedSource(
        id = id,
        url = "https://example.com/feed.xml",
        title = title,
        category = category,
        lastSyncTimestamp = null,
        logoUrl = null,
        websiteUrl = "https://example.com",
        fetchFailed = false,
        articleOpenMode = com.prof18.feedflow.core.model.ArticleOpenMode.DEFAULT,
        isHiddenFromTimeline = false,
        isPinned = false,
        isNotificationEnabled = false,
        isHideImagesEnabled = false,
    )
}

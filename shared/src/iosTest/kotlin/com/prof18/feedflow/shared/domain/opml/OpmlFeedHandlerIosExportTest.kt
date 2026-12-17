package com.prof18.feedflow.shared.domain.opml

import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.FeedSourceCategory
import com.prof18.feedflow.shared.test.TestDispatcherProvider
import com.prof18.feedflow.shared.test.generators.FeedSourceGenerator
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.Foundation.dataWithContentsOfURL
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class OpmlFeedHandlerIosExportTest {

    private val handler = OpmlFeedHandlerIos(dispatcherProvider = TestDispatcherProvider)
    private val file = NSURL.fileURLWithPath(NSTemporaryDirectory() + NSUUID().UUIDString + ".opml")

    private val category = FeedSourceCategory(id = "category", title = SPECIAL_NAME)
    private val feedsByCategory: Map<FeedSourceCategory?, List<FeedSource>> =
        mapOf(category to listOf(FeedSourceGenerator.feedSource(title = SPECIAL_NAME, category = category)))

    @AfterTest
    fun deleteFile() {
        NSFileManager.defaultManager.removeItemAtURL(file, error = null)
    }

    @Test
    fun `an export that cannot be written fails`() = runTest {
        val missingFolder = NSTemporaryDirectory() + NSUUID().UUIDString
        val output = OpmlOutput(NSURL.fileURLWithPath("$missingFolder/feeds.opml"))

        assertFailsWith<IOException> {
            handler.exportFeed(output, feedsByCategory)
        }
    }

    @Test
    fun `names with special characters survive an export and an import`() = runTest {
        handler.exportFeed(OpmlOutput(file), feedsByCategory)

        val imported = handler.generateFeedSources(OpmlInput(requireNotNull(NSData.dataWithContentsOfURL(file))))

        assertEquals(listOf(SPECIAL_NAME to SPECIAL_NAME), imported.map { it.title to it.category?.title })
    }

    private companion object {
        const val SPECIAL_NAME = """My "News" <1> & more"""
    }
}

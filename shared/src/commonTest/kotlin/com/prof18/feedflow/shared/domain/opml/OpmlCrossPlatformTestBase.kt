package com.prof18.feedflow.shared.domain.opml

import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.FeedSourceCategory
import com.prof18.feedflow.feedsync.test.loadFixture
import com.prof18.feedflow.shared.test.TestDispatcherProvider
import com.prof18.feedflow.shared.test.createOpmlInput
import com.prof18.feedflow.shared.test.generators.FeedSourceGenerator
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Checks that a file exported on one platform imports on the others. Each fixture is the real export of one
 * platform: every platform proves that it still writes its own fixture, and that it reads all of them.
 */
internal abstract class OpmlCrossPlatformTestBase(
    private val handler: OpmlFeedHandler,
    private val ownFixture: String,
) {
    abstract suspend fun export(write: suspend (OpmlOutput) -> Unit): String

    @Test
    fun `the export matches the fixture the other platforms import`() = runTest(TestDispatcherProvider.testDispatcher) {
        val exported = export { handler.exportFeed(it, FEEDS_BY_CATEGORY) }

        assertEquals(loadFixture("opml/$ownFixture"), exported)
    }

    @Test
    fun `exports from every platform import with the same feeds and categories`() = runTest(TestDispatcherProvider.testDispatcher) {
        val expected = FEEDS.map { Triple(it.title, it.url, it.category?.title) }

        for (fixture in listOf(ANDROID_FIXTURE, IOS_FIXTURE, DESKTOP_FIXTURE)) {
            val imported = handler.generateFeedSources(createOpmlInput(loadFixture("opml/$fixture")))

            assertEquals(expected, imported.map { Triple(it.title, it.url, it.category?.title) }, fixture)
        }
    }

    companion object {
        const val ANDROID_FIXTURE = "export-android.opml"
        const val IOS_FIXTURE = "export-ios.opml"
        const val DESKTOP_FIXTURE = "export-desktop.opml"

        private val CATEGORY = FeedSourceCategory(id = "category", title = "Più & 🚀")

        private val FEEDS: List<FeedSource> = listOf(
            FeedSourceGenerator.feedSource(
                title = "Juhani Lehtimäki",
                url = "https://example.com/accents",
                category = CATEGORY,
            ),
            FeedSourceGenerator.feedSource(
                title = "Sebastiano’s AI Dispatches",
                url = "https://example.com/feed?a=1&b=2",
                category = CATEGORY,
            ),
            FeedSourceGenerator.feedSource(
                title = """My "News" <1> & more""",
                url = "https://example.com/markup",
                category = CATEGORY,
            ),
            FeedSourceGenerator.feedSource(title = "Emoji 🚀", url = "https://example.com/emoji"),
            FeedSourceGenerator.feedSource(title = "日本語", url = "https://example.com/japanese"),
        )

        private val FEEDS_BY_CATEGORY = FEEDS.groupBy { it.category }
    }
}

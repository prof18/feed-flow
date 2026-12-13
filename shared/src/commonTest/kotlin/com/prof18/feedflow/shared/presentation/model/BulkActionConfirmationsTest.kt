package com.prof18.feedflow.shared.presentation.model

import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.i18n.EnFeedFlowStrings
import com.prof18.feedflow.shared.test.KoinTestBase
import com.prof18.feedflow.shared.test.generators.CategoryGenerator
import com.prof18.feedflow.shared.test.generators.FeedSourceGenerator
import kotlin.test.Test
import kotlin.test.assertEquals

class BulkActionConfirmationsTest : KoinTestBase() {
    private val tech = FeedFilter.Category(CategoryGenerator.category(title = "Tech"))
    private val source = FeedFilter.Source(FeedSourceGenerator.feedSource(title = "Tech News"))

    @Test
    fun `mark all read title covers every article in Timeline and Read`() {
        assertEquals("Mark all articles as read?", markAllReadTitle(FeedFilter.Timeline))
        assertEquals("Mark all articles as read?", markAllReadTitle(FeedFilter.Read))
    }

    @Test
    fun `mark all read title names bookmarks`() {
        assertEquals("Mark all bookmarks as read?", markAllReadTitle(FeedFilter.Bookmarks))
    }

    @Test
    fun `mark all read title names the category or feed or Uncategorized`() {
        assertEquals("Mark all articles in Tech as read?", markAllReadTitle(tech))
        assertEquals("Mark all articles in Tech News as read?", markAllReadTitle(source))
        assertEquals(
            "Mark all articles in Uncategorized as read?",
            markAllReadTitle(FeedFilter.Uncategorized),
        )
    }

    @Test
    fun `delete title covers all feeds in Read and Bookmarks`() {
        assertEquals("Delete week-old articles from all feeds?", clearOldTitle(FeedFilter.Read))
        assertEquals("Delete week-old articles from all feeds?", clearOldTitle(FeedFilter.Bookmarks))
    }

    @Test
    fun `delete title names the Timeline or category or feed or Uncategorized`() {
        assertEquals("Delete week-old articles in Timeline?", clearOldTitle(FeedFilter.Timeline))
        assertEquals("Delete week-old articles in Tech?", clearOldTitle(tech))
        assertEquals("Delete week-old articles in Tech News?", clearOldTitle(source))
        assertEquals("Delete week-old articles in Uncategorized?", clearOldTitle(FeedFilter.Uncategorized))
    }

    private fun markAllReadTitle(filter: FeedFilter) = EnFeedFlowStrings.markAllReadConfirmationTitle(filter)

    private fun clearOldTitle(filter: FeedFilter) = EnFeedFlowStrings.clearOldArticlesConfirmationTitle(filter)
}

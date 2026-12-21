package com.prof18.feedflow.shared.presentation

import com.prof18.feedflow.core.model.CategoryWithUnreadCount
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedSourceCategory
import com.prof18.feedflow.core.model.FeedSourceWithUnreadCount
import com.prof18.feedflow.shared.data.SettingsRepository
import com.prof18.feedflow.shared.domain.feed.FeedSourcesRepository
import com.prof18.feedflow.shared.domain.feed.sidebarCategoryOrder
import com.prof18.feedflow.shared.domain.feedcategories.FeedCategoryRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf

class GetNextFeedFilterOrNullUseCase internal constructor(
    private val feedSourcesRepository: FeedSourcesRepository,
    private val feedCategoryRepository: FeedCategoryRepository,
    private val settingsRepository: SettingsRepository,
) {

    // Timeline, Read and Bookmarks have no next feed, so they don't watch the unread counts.
    @OptIn(ExperimentalCoroutinesApi::class)
    operator fun invoke(currentFeedFilter: Flow<FeedFilter>): Flow<FeedFilter?> =
        currentFeedFilter.flatMapLatest { filter ->
            when (filter) {
                FeedFilter.Timeline, FeedFilter.Read, FeedFilter.Bookmarks -> flowOf(null)
                is FeedFilter.Category, FeedFilter.Uncategorized, is FeedFilter.Source -> nextAfter(filter)
            }
        }

    private fun nextAfter(filter: FeedFilter): Flow<FeedFilter?> = combine(
        feedSourcesRepository.observeFeedSourcesByCategoryWithUnreadCount(),
        feedCategoryRepository.observeCategoriesWithUnreadCount(),
        settingsRepository.uncategorizedPositionFlow,
    ) { sourcesByCategory, categories, uncategorizedPosition ->
        val sidebar = sidebarEntries(sourcesByCategory, categories, uncategorizedPosition)
        when (filter) {
            is FeedFilter.Category -> nextCategory(filter.feedCategory.id, sidebar)
            is FeedFilter.Source -> nextSource(filter.feedSource.id, sourcesByCategory)
            else -> nextCategory(currentId = null, sidebar)
        }
    }

    // The category is null for Uncategorized, which the sidebar shows only when it has feeds.
    private fun sidebarEntries(
        sourcesByCategory: Map<FeedSourceCategory?, List<FeedSourceWithUnreadCount>>,
        categories: List<CategoryWithUnreadCount>,
        uncategorizedPosition: Int,
    ): List<Pair<FeedSourceCategory?, Long>> {
        val uncategorized = sourcesByCategory[null]?.let { feeds -> null to feeds.sumOf { it.unreadCount } }
        return (categories.map { it.category to it.unreadCount } + listOfNotNull(uncategorized))
            .sortedWith(compareBy(sidebarCategoryOrder(uncategorizedPosition)) { it.first })
    }

    private fun nextCategory(currentId: String?, sidebar: List<Pair<FeedSourceCategory?, Long>>): FeedFilter? {
        val currentIndex = sidebar.indexOfFirst { (category, _) -> category?.id == currentId }
        if (currentIndex == -1) return null
        val (category, _) = sidebar.drop(currentIndex + 1).firstOrNull { (_, unread) -> unread > 0 } ?: return null
        return category?.let(FeedFilter::Category) ?: FeedFilter.Uncategorized
    }

    private fun nextSource(
        currentId: String,
        sourcesByCategory: Map<FeedSourceCategory?, List<FeedSourceWithUnreadCount>>,
    ): FeedFilter? = sourcesByCategory.values
        .firstOrNull { feeds -> feeds.any { it.feedSource.id == currentId } }
        ?.dropWhile { it.feedSource.id != currentId }
        ?.drop(1)
        ?.firstOrNull { it.unreadCount > 0 }
        ?.let { FeedFilter.Source(it.feedSource) }
}

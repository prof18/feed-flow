@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package com.prof18.feedflow.desktop.home

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import com.prof18.feedflow.core.model.ArticleOpenMode
import com.prof18.feedflow.core.model.CategoryName
import com.prof18.feedflow.core.model.CategoryNameValidationResult
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.FeedSourceCategory
import com.prof18.feedflow.desktop.home.drawer.DesktopFeedMoveDialog
import com.prof18.feedflow.desktop.testing.FeedFormE2eIds
import com.prof18.feedflow.desktop.ui.LocalFeedFlowStrings
import com.prof18.feedflow.desktop.ui.components.FeedFlowTheme
import com.prof18.feedflow.i18n.EnFeedFlowStrings
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DesktopFeedMoveDialogTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `the picker opens on the category the selection already sits in`() {
        val news = FeedSourceCategory(id = "category-1", title = "News")
        val tech = FeedSourceCategory(id = "category-2", title = "Tech")

        rule.setContent {
            CompositionLocalProvider(LocalFeedFlowStrings provides EnFeedFlowStrings) {
                FeedFlowTheme(darkTheme = false, useOledTheme = false) {
                    DesktopFeedMoveDialog(
                        categories = persistentListOf(news, tech),
                        feedSources = persistentListOf(feedSource(category = tech)),
                        onMove = { _, _ -> },
                        onCreateCategory = { },
                        validateCategoryName = { _, _ -> CategoryNameValidationResult.VALID },
                        onDismiss = { },
                    )
                }
            }
        }

        rule.waitUntilExactlyOneExists(hasText(EnFeedFlowStrings.cancelButton), timeoutMillis = 5_000)
        rule.onNodeWithText(tech.title).assertIsSelected()
        // There is nothing to move while the destination is the category the feed is already in.
        rule.onNodeWithText(EnFeedFlowStrings.moveButton).assertIsNotEnabled()
    }

    @Test
    fun `feeds in different categories open with nothing picked and Move disabled`() {
        val news = FeedSourceCategory(id = "category-1", title = "News")
        val tech = FeedSourceCategory(id = "category-2", title = "Tech")
        show(
            categories = persistentListOf(news, tech),
            feedSources = persistentListOf(
                feedSource(id = "source-1", category = news),
                feedSource(id = "source-2", category = tech),
            ),
        )

        rule.waitUntilExactlyOneExists(hasText(EnFeedFlowStrings.cancelButton), timeoutMillis = 5_000)
        rule.onAllNodes(isSelected()).assertCountEquals(0)
        rule.onNodeWithText(EnFeedFlowStrings.moveButton).assertIsNotEnabled()
    }

    @Test
    fun `the title names one feed or counts several`() {
        val news = FeedSourceCategory(id = "category-1", title = "News")
        val feeds = mutableStateOf(persistentListOf(feedSource(category = news)))
        show(categories = persistentListOf(news), feedSources = feeds)

        rule.waitUntilExactlyOneExists(
            hasContentDescription(EnFeedFlowStrings.moveFeedNamedTitle("Example feed")),
            timeoutMillis = 5_000,
        )
        rule.runOnIdle {
            feeds.value = persistentListOf(feedSource(id = "source-1"), feedSource(id = "source-2"))
        }
        rule.waitUntilExactlyOneExists(
            hasContentDescription(EnFeedFlowStrings.moveFeedsCountTitle(2)),
            timeoutMillis = 5_000,
        )
    }

    private fun show(
        categories: ImmutableList<FeedSourceCategory>,
        feedSources: ImmutableList<FeedSource>,
    ) = show(categories, mutableStateOf(feedSources))

    private fun show(
        categories: ImmutableList<FeedSourceCategory>,
        feedSources: androidx.compose.runtime.State<ImmutableList<FeedSource>>,
    ) {
        rule.setContent {
            CompositionLocalProvider(LocalFeedFlowStrings provides EnFeedFlowStrings) {
                FeedFlowTheme(darkTheme = false, useOledTheme = false) {
                    DesktopFeedMoveDialog(
                        categories = categories,
                        feedSources = feedSources.value,
                        onMove = { _, _ -> },
                        onCreateCategory = { },
                        validateCategoryName = { _, _ -> CategoryNameValidationResult.VALID },
                        onDismiss = { },
                    )
                }
            }
        }
    }

    @Test
    fun `a category created from the dialog becomes the move destination`() {
        val created = mutableListOf<CategoryName>()
        var categories: ImmutableList<FeedSourceCategory> by mutableStateOf(persistentListOf())
        var moved: Pair<List<FeedSource>, FeedSourceCategory?>? = null
        val source = feedSource()

        rule.setContent {
            CompositionLocalProvider(LocalFeedFlowStrings provides EnFeedFlowStrings) {
                FeedFlowTheme(darkTheme = false, useOledTheme = false) {
                    DesktopFeedMoveDialog(
                        categories = categories,
                        feedSources = persistentListOf(source),
                        onMove = { sources, category -> moved = sources to category },
                        onCreateCategory = { name ->
                            created += name
                            categories = (categories + FeedSourceCategory(id = "created-1", title = name.name))
                                .toImmutableList()
                        },
                        validateCategoryName = { _, _ -> CategoryNameValidationResult.VALID },
                        onDismiss = { },
                    )
                }
            }
        }

        rule.waitUntilExactlyOneExists(hasText(EnFeedFlowStrings.cancelButton), timeoutMillis = 5_000)
        rule.onNodeWithText(EnFeedFlowStrings.desktopNewCategoryMenu)
            .performSemanticsAction(SemanticsActions.OnClick) { it() }

        rule.waitUntilExactlyOneExists(hasText(EnFeedFlowStrings.newCategoryHint), timeoutMillis = 5_000)
        rule.onNodeWithTag(FeedFormE2eIds.CATEGORY_ADD_INPUT).performTextInput("Reading")
        rule.onNodeWithTag(FeedFormE2eIds.CATEGORY_ADD_CONFIRM)
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        rule.waitUntilDoesNotExist(hasText(EnFeedFlowStrings.newCategoryHint), timeoutMillis = 5_000)

        rule.runOnIdle { assertEquals(listOf(CategoryName("Reading")), created) }
        // The new category is picked for the move without a second trip through the list.
        rule.waitUntilExactlyOneExists(hasText("Reading") and isSelected(), timeoutMillis = 5_000)

        confirmMove()
        rule.waitUntil(timeoutMillis = 5_000) { moved != null }
        rule.runOnIdle {
            assertEquals(listOf(source), moved?.first)
            assertEquals("created-1", moved?.second?.id)
        }
    }

    @Test
    fun `picking no category moves a categorised feed out of its category`() {
        val category = FeedSourceCategory(id = "category-1", title = "News")
        var moved: Pair<List<FeedSource>, FeedSourceCategory?>? = null
        val source = feedSource(category = category)

        rule.setContent {
            CompositionLocalProvider(LocalFeedFlowStrings provides EnFeedFlowStrings) {
                FeedFlowTheme(darkTheme = false, useOledTheme = false) {
                    DesktopFeedMoveDialog(
                        categories = persistentListOf(category),
                        feedSources = persistentListOf(source),
                        onMove = { sources, destination -> moved = sources to destination },
                        onCreateCategory = { },
                        validateCategoryName = { _, _ -> CategoryNameValidationResult.VALID },
                        onDismiss = { },
                    )
                }
            }
        }

        rule.waitUntilExactlyOneExists(hasText(EnFeedFlowStrings.cancelButton), timeoutMillis = 5_000)
        rule.onNodeWithText(EnFeedFlowStrings.noCategory)
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        rule.waitUntilExactlyOneExists(hasText(EnFeedFlowStrings.noCategory) and isSelected(), timeoutMillis = 5_000)
        confirmMove()
        rule.waitUntil(timeoutMillis = 5_000) { moved != null }

        rule.runOnIdle {
            assertEquals(listOf(source), moved?.first)
            assertNull(moved?.second)
        }
    }

    // A click on a still-disabled Move is silently dropped, so wait for the destination to enable it.
    private fun confirmMove() {
        rule.waitUntilExactlyOneExists(hasText(EnFeedFlowStrings.moveButton) and isEnabled(), timeoutMillis = 5_000)
        rule.onNodeWithText(EnFeedFlowStrings.moveButton)
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
    }

    private fun feedSource(id: String = "source-1", category: FeedSourceCategory? = null) = FeedSource(
        id = id,
        url = "https://example.com/feed.xml",
        title = "Example feed",
        category = category,
        logoUrl = null,
        websiteUrl = "https://example.com",
        lastSyncTimestamp = null,
        fetchFailed = false,
        articleOpenMode = ArticleOpenMode.DEFAULT,
        isHiddenFromTimeline = false,
        isPinned = false,
        isNotificationEnabled = false,
        isHideImagesEnabled = false,
    )
}

package com.prof18.feedflow.desktop.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.prof18.feedflow.core.model.CategoryNameValidationResult
import com.prof18.feedflow.core.model.DrawerItem
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedFontSizes
import com.prof18.feedflow.core.model.FeedItemDisplaySettings
import com.prof18.feedflow.core.model.FeedLayout
import com.prof18.feedflow.core.model.FeedSourceCategory
import com.prof18.feedflow.core.model.FeedUpdateStatus
import com.prof18.feedflow.core.model.FinishedFeedUpdateStatus
import com.prof18.feedflow.core.model.NavDrawerState
import com.prof18.feedflow.core.model.NoFeedSourcesStatus
import com.prof18.feedflow.core.model.StartedFeedUpdateStatus
import com.prof18.feedflow.core.model.SwipeActionType
import com.prof18.feedflow.core.model.SwipeActions
import com.prof18.feedflow.core.model.ThemeMode
import com.prof18.feedflow.desktop.ui.DesktopFeedbackState
import com.prof18.feedflow.desktop.ui.FeedListActions
import com.prof18.feedflow.desktop.ui.FeedManagementActions
import com.prof18.feedflow.desktop.ui.LocalFeedFlowStrings
import com.prof18.feedflow.desktop.ui.ShareBehavior
import com.prof18.feedflow.desktop.ui.components.FeedFlowTheme
import com.prof18.feedflow.i18n.EnFeedFlowStrings
import com.prof18.feedflow.shared.presentation.model.HomeDisplayState
import com.prof18.feedflow.shared.presentation.model.NextFeedDisplayState
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class DesktopNoFeedsStateTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `compact dark empty state offers add, suggestions, import and accounts`() {
        val calls = mutableListOf<String>()
        setNoFeedsContent(
            width = 360.dp,
            darkTheme = true,
            useOledTheme = false,
            onAddFeed = { calls += "add" },
            onSuggestions = { calls += "suggestions" },
            onImportFeeds = { calls += "import" },
            onAccounts = { calls += "accounts" },
        )

        rule.onNodeWithText(EnFeedFlowStrings.noFeedsYetTitle).assertIsDisplayed()
        actionLabels.forEach { rule.onNodeWithText(it).assertIsDisplayed().performClick() }
        assertEquals(listOf("add", "suggestions", "import", "accounts"), calls)
    }

    @Test
    fun `actual empty library Light actions remain readable with enlarged text`() {
        assertLargeActions(darkTheme = false, useOledTheme = false, direction = LayoutDirection.Ltr)
    }

    @Test
    fun `actual empty library OLED RTL actions remain readable with enlarged text`() {
        assertLargeActions(darkTheme = true, useOledTheme = true, direction = LayoutDirection.Rtl)
    }

    private fun assertLargeActions(darkTheme: Boolean, useOledTheme: Boolean, direction: LayoutDirection) {
        val calls = mutableListOf<String>()
        setNoFeedsContent(
            width = 360.dp,
            darkTheme = darkTheme,
            useOledTheme = useOledTheme,
            onAddFeed = { calls += "add" },
            onSuggestions = { calls += "suggestions" },
            onImportFeeds = { calls += "import" },
            onAccounts = { calls += "accounts" },
            fontScale = 2f,
            direction = direction,
        )
        actionLabels.forEach { label ->
            val node = rule.onNodeWithText(label)
            node.performScrollTo().assertIsDisplayed()
            val layouts = mutableListOf<TextLayoutResult>()
            node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertFalse(layouts.single().hasVisualOverflow, "$label must not clip")
            node.performClick()
        }
        assertEquals(listOf("add", "suggestions", "import", "accounts"), calls)
    }

    @Test
    fun `loading empty timeline shows progress instead of no feeds actions`() {
        rule.setContent {
            CompositionLocalProvider(LocalFeedFlowStrings provides EnFeedFlowStrings) {
                FeedFlowTheme(darkTheme = false, useOledTheme = false) {
                    Box(Modifier.requiredSize(width = 500.dp, height = 400.dp)) {
                        DesktopHomeScreenContent(
                            displayState = displayState(StartedFeedUpdateStatus),
                            feedListActions = feedListActions(),
                            feedManagementActions = feedManagementActions(onAddFeed = {}),
                            shareBehavior = shareBehavior(),
                            listState = remember { LazyListState() },
                            snackbarHostState = remember { DesktopFeedbackState() },
                            onSearchClick = {},
                            pendingNewArticlesCount = 0,
                            onShowNewArticlesClicked = {},
                            onImportFeedsClick = {},
                            onAccountsClick = {},
                        )
                    }
                }
            }
        }

        rule.onNodeWithText(EnFeedFlowStrings.noFeedsYetTitle).assertDoesNotExist()
        rule.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)).assertExists()
    }

    @Test
    fun `a selected feed shows neither the empty state nor an early spinner while it loads`() {
        var state by mutableStateOf(displayState(FinishedFeedUpdateStatus, isSwitchingFeed = true))
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CompositionLocalProvider(LocalFeedFlowStrings provides EnFeedFlowStrings) {
                FeedFlowTheme(darkTheme = false, useOledTheme = false) {
                    Box(Modifier.requiredSize(width = 500.dp, height = 400.dp)) {
                        DesktopHomeScreenContent(
                            displayState = state,
                            feedListActions = feedListActions(),
                            feedManagementActions = feedManagementActions(onAddFeed = {}),
                            shareBehavior = shareBehavior(),
                            listState = remember { LazyListState() },
                            snackbarHostState = remember { DesktopFeedbackState() },
                            onSearchClick = {},
                            pendingNewArticlesCount = 0,
                            onShowNewArticlesClicked = {},
                            onImportFeedsClick = {},
                            onAccountsClick = {},
                        )
                    }
                }
            }
        }
        val emptyMessage = rule.onNodeWithText(EnFeedFlowStrings.emptyFeedMessage)
        val spinner = rule.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate))

        rule.mainClock.advanceTimeBy(200)
        emptyMessage.assertDoesNotExist()
        spinner.assertDoesNotExist()

        rule.mainClock.advanceTimeBy(200)
        emptyMessage.assertDoesNotExist()
        spinner.assertIsDisplayed()

        state = displayState(FinishedFeedUpdateStatus)
        rule.mainClock.advanceTimeBy(1_000)
        emptyMessage.assertIsDisplayed()
        spinner.assertDoesNotExist()
    }

    @Test
    fun `actual empty timeline keeps actions readable and inside compact host`() {
        val theme = mutableStateOf(ThemeMode.LIGHT)
        val fontScale = mutableFloatStateOf(1f)
        val direction = mutableStateOf(LayoutDirection.Ltr)
        val calls = mutableListOf<String>()
        setEmptyTimelineContent(
            theme = theme,
            fontScale = fontScale,
            direction = direction,
            filter = mutableStateOf(FeedFilter.Timeline),
            onRefresh = { calls += "refresh" },
            onDrawer = { calls += "drawer" },
            onNext = { calls += "next" },
        )
        val labels = listOf(
            EnFeedFlowStrings.refreshFeeds,
            EnFeedFlowStrings.openAnotherFeed,
            EnFeedFlowStrings.nextFeedButton("Kotlin"),
        )
        for (scale in listOf(1f, 2f)) {
            for (layoutDirection in LayoutDirection.entries) {
                for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK, ThemeMode.OLED)) {
                    rule.runOnIdle {
                        fontScale.value = scale
                        direction.value = layoutDirection
                        theme.value = mode
                    }
                    labels.forEach(::assertReadableInHost)
                }
            }
        }
        labels.forEach { rule.onNodeWithText(it).performClick() }
        assertEquals(listOf("refresh", "drawer", "next"), calls)
    }

    @Test
    fun `empty read and bookmarks return to timeline and keep drawer and next actions`() {
        val filter = mutableStateOf<FeedFilter>(FeedFilter.Read)
        val calls = mutableListOf<String>()
        setEmptyTimelineContent(
            theme = mutableStateOf(ThemeMode.OLED),
            fontScale = mutableFloatStateOf(2f),
            direction = mutableStateOf(LayoutDirection.Rtl),
            filter = filter,
            onRefresh = { calls += "refresh" },
            onTimeline = { calls += "timeline" },
            onDrawer = { calls += "drawer" },
            onNext = { calls += "next" },
        )
        listOf(
            FeedFilter.Read to EnFeedFlowStrings.readArticlesEmptyScreenMessage,
            FeedFilter.Bookmarks to EnFeedFlowStrings.bookmarkedArticlesEmptyScreenMessage,
        ).forEach { (currentFilter, message) ->
            rule.runOnIdle {
                filter.value = currentFilter
                calls.clear()
            }
            assertReadableInHost(message)
            listOf(
                EnFeedFlowStrings.emptyScreenBackToTimeline,
                EnFeedFlowStrings.openAnotherFeed,
                EnFeedFlowStrings.nextFeedButton("Kotlin"),
            )
                .forEach { label ->
                    assertReadableInHost(label)
                    rule.onNodeWithText(label).performClick()
                }
            rule.onNodeWithText(EnFeedFlowStrings.refreshFeeds).assertDoesNotExist()
            assertEquals(listOf("timeline", "drawer", "next"), calls)
        }
    }

    @Test
    fun `empty timeline hides open another feed while the sidebar is visible`() {
        setEmptyTimelineContent(
            theme = mutableStateOf(ThemeMode.LIGHT),
            fontScale = mutableFloatStateOf(1f),
            direction = mutableStateOf(LayoutDirection.Ltr),
            filter = mutableStateOf(FeedFilter.Timeline),
            isDrawerOpen = true,
        )
        rule.onNodeWithText(EnFeedFlowStrings.refreshFeeds).assertIsDisplayed()
        rule.onNodeWithText(EnFeedFlowStrings.openAnotherFeed).assertDoesNotExist()
    }

    @Test
    fun `empty category shows its own state and Add feed`() {
        var addFeedClicks = 0
        setEmptyTimelineContent(
            theme = mutableStateOf(ThemeMode.LIGHT),
            fontScale = mutableFloatStateOf(1f),
            direction = mutableStateOf(LayoutDirection.Ltr),
            filter = mutableStateOf(FeedFilter.Category(feedCategory = emptyCategory)),
            navDrawerState = emptyCategoryDrawer(),
            onAddFeed = { addFeedClicks++ },
        )
        assertReadableInHost(EnFeedFlowStrings.emptyCategoryMessage)
        rule.onNodeWithText(EnFeedFlowStrings.emptyCategoryHint).assertDoesNotExist()
        rule.onNodeWithText(EnFeedFlowStrings.refreshFeeds).assertDoesNotExist()
        rule.onNodeWithText(EnFeedFlowStrings.emptyFeedMessage).assertDoesNotExist()
        rule.onNodeWithText(EnFeedFlowStrings.addFeed).performClick()
        rule.runOnIdle { assertEquals(1, addFeedClicks) }
    }

    @Test
    fun `empty category wins over the no-feeds state`() {
        setEmptyTimelineContent(
            theme = mutableStateOf(ThemeMode.LIGHT),
            fontScale = mutableFloatStateOf(1f),
            direction = mutableStateOf(LayoutDirection.Ltr),
            filter = mutableStateOf(FeedFilter.Category(feedCategory = emptyCategory)),
            navDrawerState = emptyCategoryDrawer(),
            status = NoFeedSourcesStatus,
        )
        rule.onNodeWithText(EnFeedFlowStrings.emptyCategoryMessage).assertIsDisplayed()
        rule.onNodeWithText(EnFeedFlowStrings.noFeedsYetTitle).assertDoesNotExist()
    }

    private fun emptyCategoryDrawer() = NavDrawerState(
        categories = persistentListOf(DrawerItem.DrawerCategory(category = emptyCategory, unreadCount = 0)),
    )

    private fun assertReadableInHost(label: String) {
        val host = rule.onNodeWithTag("empty-state-host").fetchSemanticsNode().boundsInRoot
        val node = rule.onNodeWithText(label)
        node.assertIsDisplayed()
        val layouts = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertFalse(layouts.single().hasVisualOverflow, "$label must not clip: ${layouts.single().size}")
        val bounds = node.fetchSemanticsNode().boundsInRoot
        assertFalse(bounds.left < host.left || bounds.top < host.top, "$label: $bounds in $host")
        assertFalse(bounds.right > host.right || bounds.bottom > host.bottom, "$label: $bounds in $host")
    }

    private fun setNoFeedsContent(
        width: androidx.compose.ui.unit.Dp,
        darkTheme: Boolean,
        useOledTheme: Boolean,
        onAddFeed: () -> Unit = {},
        onSuggestions: () -> Unit = {},
        onImportFeeds: () -> Unit = {},
        onAccounts: () -> Unit = {},
        fontScale: Float = 1f,
        direction: LayoutDirection = LayoutDirection.Ltr,
    ) {
        rule.setContent {
            CompositionLocalProvider(
                LocalFeedFlowStrings provides EnFeedFlowStrings,
                LocalDensity provides Density(LocalDensity.current.density, fontScale),
                LocalLayoutDirection provides direction,
            ) {
                FeedFlowTheme(darkTheme = darkTheme, useOledTheme = useOledTheme) {
                    Box(Modifier.requiredSize(width = width, height = 400.dp)) {
                        DesktopHomeScreenContent(
                            displayState = displayState(NoFeedSourcesStatus),
                            feedListActions = feedListActions(),
                            feedManagementActions = feedManagementActions(onAddFeed, onSuggestions),
                            shareBehavior = shareBehavior(),
                            listState = remember { LazyListState() },
                            snackbarHostState = remember { DesktopFeedbackState() },
                            onSearchClick = {},
                            pendingNewArticlesCount = 0,
                            onShowNewArticlesClicked = {},
                            onImportFeedsClick = onImportFeeds,
                            onAccountsClick = onAccounts,
                        )
                    }
                }
            }
        }
    }

    private fun setEmptyTimelineContent(
        theme: State<ThemeMode>,
        fontScale: State<Float>,
        direction: State<LayoutDirection>,
        filter: State<FeedFilter>,
        onRefresh: () -> Unit = {},
        onTimeline: () -> Unit = {},
        onDrawer: () -> Unit = {},
        onNext: () -> Unit = {},
        isDrawerOpen: Boolean = false,
        navDrawerState: NavDrawerState = NavDrawerState(),
        status: FeedUpdateStatus = FinishedFeedUpdateStatus,
        onAddFeed: () -> Unit = {},
    ) {
        rule.setContent {
            CompositionLocalProvider(
                LocalFeedFlowStrings provides EnFeedFlowStrings,
                LocalDensity provides Density(LocalDensity.current.density, fontScale.value),
                LocalLayoutDirection provides direction.value,
            ) {
                FeedFlowTheme(theme.value != ThemeMode.LIGHT, theme.value == ThemeMode.OLED) {
                    Box(Modifier.requiredSize(width = 360.dp, height = 500.dp).testTag("empty-state-host")) {
                        DesktopHomeScreenContent(
                            displayState = displayState(
                                status = status,
                                filter = filter.value,
                                nextFeedDisplayState = NextFeedDisplayState.NextFeedDisplayEnabledState("Kotlin"),
                                navDrawerState = navDrawerState,
                            ),
                            feedListActions = feedListActions(
                                onRefresh = onRefresh,
                                onTimeline = onTimeline,
                                onNext = onNext,
                            ),
                            feedManagementActions = feedManagementActions(onAddFeed),
                            shareBehavior = shareBehavior(),
                            listState = remember { LazyListState() },
                            snackbarHostState = remember { DesktopFeedbackState() },
                            onSearchClick = {},
                            pendingNewArticlesCount = 0,
                            onShowNewArticlesClicked = {},
                            onImportFeedsClick = {},
                            onAccountsClick = {},
                            isDrawerOpen = isDrawerOpen,
                            onDrawerMenuClick = onDrawer,
                        )
                    }
                }
            }
        }
    }

    private fun displayState(
        status: FeedUpdateStatus,
        filter: FeedFilter = FeedFilter.Timeline,
        nextFeedDisplayState: NextFeedDisplayState = NextFeedDisplayState.NextFeedDisplayDisabledState,
        navDrawerState: NavDrawerState = NavDrawerState(),
        isSwitchingFeed: Boolean = false,
    ) = HomeDisplayState(
        feedItems = persistentListOf(),
        navDrawerState = navDrawerState,
        unReadCount = 0,
        isUnreadCountHidden = false,
        feedUpdateStatus = status,
        feedFontSizes = FeedFontSizes(),
        currentFeedFilter = filter,
        nextFeedDisplayState = nextFeedDisplayState,
        swipeActions = SwipeActions(SwipeActionType.NONE, SwipeActionType.NONE),
        feedLayout = FeedLayout.LIST,
        isGridLayoutEnabled = false,
        feedItemDisplaySettings = FeedItemDisplaySettings(),
        isSwitchingFeed = isSwitchingFeed,
    )

    private fun feedListActions(
        onRefresh: () -> Unit = {},
        onTimeline: () -> Unit = {},
        onNext: () -> Unit = {},
    ) = FeedListActions(
        onClearOldArticlesClicked = {},
        onDeleteDatabaseClick = {},
        refreshData = onRefresh,
        requestNewData = {},
        markAllRead = {},
        onBackToTimelineClick = onTimeline,
        onVisibleFeedItemsChanged = {},
        markAsRead = {},
        openUrl = {},
        openInBrowser = {},
        updateBookmarkStatus = { _, _ -> },
        updateReadStatus = { _, _ -> },
        markAllAboveAsRead = {},
        markAllBelowAsRead = {},
        onNavigateNext = onNext,
    )

    private fun feedManagementActions(
        onAddFeed: () -> Unit,
        onSuggestions: () -> Unit = {},
    ) = FeedManagementActions(
        onAddFeedClick = onAddFeed,
        onFeedFilterSelected = {},
        onEditFeedClick = {},
        onDeleteFeedSourceClick = {},
        onPinFeedClick = {},
        onEditCategoryClick = { _, _ -> },
        validateCategoryName = { _, _ -> CategoryNameValidationResult.VALID },
        onDeleteCategoryClick = {},
        onOpenWebsite = {},
        onFeedSuggestionsClick = onSuggestions,
    )

    private val actionLabels = listOf(
        EnFeedFlowStrings.addFeed,
        EnFeedFlowStrings.feedSuggestionsLink,
        EnFeedFlowStrings.importFromOpmlButton,
        EnFeedFlowStrings.syncWithAccountButton,
    )

    private val emptyCategory = FeedSourceCategory(id = "empty", title = "Empty")

    private fun shareBehavior() = ShareBehavior(
        onShareClick = {},
        shareLinkTitle = EnFeedFlowStrings.menuCopyLink,
        shareCommentsTitle = EnFeedFlowStrings.menuCopyLinkComments,
    )
}

package com.prof18.feedflow.desktop.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.prof18.feedflow.core.model.DownloadingOlderArticlesStatus
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.model.FeedItemUrlInfo
import com.prof18.feedflow.core.model.FeedLayout
import com.prof18.feedflow.core.model.NoFeedSourcesStatus
import com.prof18.feedflow.desktop.ui.DesktopFeedbackState
import com.prof18.feedflow.desktop.ui.FeedListActions
import com.prof18.feedflow.desktop.ui.FeedManagementActions
import com.prof18.feedflow.desktop.ui.LocalFeedFlowStrings
import com.prof18.feedflow.desktop.ui.LocalReduceMotion
import com.prof18.feedflow.desktop.ui.ShareBehavior
import com.prof18.feedflow.desktop.ui.components.DesktopArticleList
import com.prof18.feedflow.desktop.ui.components.DesktopHomeToolbar
import com.prof18.feedflow.desktop.ui.components.FeedFlowVerticalScrollbar
import com.prof18.feedflow.desktop.ui.components.LoadingSpinner
import com.prof18.feedflow.desktop.ui.components.SnackbarHost
import com.prof18.feedflow.desktop.ui.components.articleCardContainerColor
import com.prof18.feedflow.desktop.ui.components.floatingSurface
import com.prof18.feedflow.desktop.ui.components.rememberLoadingPhase
import com.prof18.feedflow.desktop.ui.scrollToItemConditionally
import com.prof18.feedflow.shared.presentation.LoadingPhase
import com.prof18.feedflow.shared.presentation.model.HomeDisplayState
import com.prof18.feedflow.shared.presentation.model.NextFeedDisplayState
import kotlinx.coroutines.launch
import org.jetbrains.jewel.foundation.theme.JewelTheme
import org.jetbrains.jewel.ui.component.CircularProgressIndicator
import org.jetbrains.jewel.ui.component.DefaultButton
import org.jetbrains.jewel.ui.component.OutlinedButton
import org.jetbrains.jewel.ui.component.Text
import org.jetbrains.jewel.ui.theme.linkStyle
import java.text.NumberFormat

@Composable
internal fun DesktopHomeScreenContent(
    displayState: HomeDisplayState,
    feedListActions: FeedListActions,
    feedManagementActions: FeedManagementActions,
    shareBehavior: ShareBehavior,
    listState: LazyListState,
    snackbarHostState: DesktopFeedbackState,
    onSearchClick: () -> Unit,
    pendingNewArticlesCount: Int,
    onShowNewArticlesClicked: () -> Unit,
    onImportFeedsClick: () -> Unit,
    onAccountsClick: () -> Unit,
    modifier: Modifier = Modifier,
    gridState: LazyStaggeredGridState = rememberLazyStaggeredGridState(),
    showDrawerMenu: Boolean = true,
    isGridLayoutAllowed: Boolean = true,
    isDrawerOpen: Boolean = false,
    onDrawerMenuClick: () -> Unit = {},
    selectedArticleId: String? = null,
    revealArticleId: String? = null,
    onArticleRevealed: () -> Unit = {},
    focusArticleId: String? = null,
    onArticleFocused: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalReduceMotion.current
    var isGrid by remember { mutableStateOf(false) }
    val bodyFocusRequester = remember { FocusRequester() }
    val toolbarFocusRequester = remember { FocusRequester() }
    var newArticlesFocused by remember { mutableStateOf(false) }
    var scrollActionFocused by remember { mutableStateOf(false) }
    var keepScrollActionVisible by remember { mutableStateOf(false) }
    val strings = LocalFeedFlowStrings.current
    val actionHeight = with(LocalDensity.current) { JewelTheme.defaultTextStyle.lineHeight.toDp() } + 16.dp
    val showScrollToTop by remember {
        derivedStateOf {
            if (isGrid) {
                gridState.firstVisibleItemIndex > 1
            } else {
                listState.firstVisibleItemIndex > 1
            }
        }
    }
    fun scrollToTop(restoreFocus: Boolean = false) {
        if (restoreFocus) keepScrollActionVisible = true
        scope.launch {
            try {
                if (isGrid) {
                    gridState.scrollToItemConditionally(0, reduceMotionEnabled = reduceMotion)
                } else {
                    listState.scrollToItemConditionally(0, reduceMotionEnabled = reduceMotion)
                }
                if (restoreFocus && scrollActionFocused) bodyFocusRequester.requestFocus()
            } finally {
                if (restoreFocus) keepScrollActionVisible = false
            }
        }
    }
    Column(modifier = modifier.background(JewelTheme.globalColors.panelBackground)) {
        DesktopHomeToolbar(
            currentFeedFilter = displayState.currentFeedFilter,
            unReadCount = displayState.unReadCount ?: 0,
            isUnreadCountHidden = displayState.isUnreadCountHidden,
            showDrawerMenu = showDrawerMenu,
            isDrawerOpen = isDrawerOpen,
            onDrawerMenuClick = onDrawerMenuClick,
            onClick = { scrollToTop() },
            onSearchClick = onSearchClick,
            onRefreshClick = feedListActions.refreshData,
            isRefreshing = displayState.feedUpdateStatus.isLoading(),
            refreshEnabled = feedListActions.refreshEnabled,
            modifier = Modifier.focusRequester(toolbarFocusRequester),
        )
        Box(
            Modifier.fillMaxWidth().height(1.dp)
                .background(JewelTheme.globalColors.borders.normal.copy(alpha = 0.35f)),
        )
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            Box(Modifier.fillMaxSize().focusRequester(bodyFocusRequester)) {
                HomeFeedBody(
                    displayState = displayState,
                    feedListActions = feedListActions,
                    feedManagementActions = feedManagementActions,
                    shareBehavior = shareBehavior,
                    listState = listState,
                    gridState = gridState,
                    isGridLayoutAllowed = isGridLayoutAllowed,
                    onImportFeedsClick = onImportFeedsClick,
                    onAccountsClick = onAccountsClick,
                    showDrawerMenu = showDrawerMenu,
                    onDrawerMenuClick = onDrawerMenuClick,
                    isDrawerOpen = isDrawerOpen,
                    onGridArrangementChanged = { isGrid = it },
                    isGrid = isGrid,
                    selectedArticleId = selectedArticleId,
                    revealArticleId = revealArticleId,
                    onArticleRevealed = onArticleRevealed,
                    focusArticleId = focusArticleId,
                    onArticleFocused = onArticleFocused,
                )
            }
            if (pendingNewArticlesCount > 0) {
                DefaultButton(
                    onClick = {
                        if (newArticlesFocused) toolbarFocusRequester.requestFocus()
                        onShowNewArticlesClicked()
                    },
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp).floatingSurface()
                        .heightIn(min = actionHeight)
                        .onFocusChanged { newArticlesFocused = it.isFocused },
                ) {
                    val count = if (pendingNewArticlesCount >= MaxNewArticlesCount) {
                        "$MaxNewArticlesCount+"
                    } else {
                        pendingNewArticlesCount.toString()
                    }
                    Text(strings.newArticlesButton(count))
                }
            }
            if (showScrollToTop || keepScrollActionVisible) {
                OutlinedButton(
                    onClick = {
                        if (!keepScrollActionVisible) scrollToTop(restoreFocus = scrollActionFocused)
                    },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).floatingSurface()
                        .heightIn(min = actionHeight)
                        .onFocusChanged { scrollActionFocused = it.isFocused },
                ) {
                    Text(strings.scrollToTopButtonContentDescription)
                }
            }
            SnackbarHost(snackbarHostState, modifier = Modifier.align(Alignment.BottomCenter))
        }
    }
}

@Composable
private fun HomeFeedBody(
    displayState: HomeDisplayState,
    feedListActions: FeedListActions,
    feedManagementActions: FeedManagementActions,
    shareBehavior: ShareBehavior,
    listState: LazyListState,
    gridState: LazyStaggeredGridState,
    isGridLayoutAllowed: Boolean,
    onImportFeedsClick: () -> Unit,
    onAccountsClick: () -> Unit,
    showDrawerMenu: Boolean,
    onDrawerMenuClick: () -> Unit,
    isDrawerOpen: Boolean,
    onGridArrangementChanged: (Boolean) -> Unit,
    isGrid: Boolean,
    selectedArticleId: String?,
    revealArticleId: String?,
    onArticleRevealed: () -> Unit,
    focusArticleId: String?,
    onArticleFocused: () -> Unit,
) {
    val strings = LocalFeedFlowStrings.current
    val actionHeight = with(LocalDensity.current) { JewelTheme.defaultTextStyle.lineHeight.toDp() } + 16.dp
    val focusManager = LocalFocusManager.current
    val isEmptyCategory = remember(displayState.navDrawerState, displayState.currentFeedFilter) {
        isCategoryWithoutFeeds(displayState.navDrawerState, displayState.currentFeedFilter)
    }
    val switchLoadingPhase = rememberLoadingPhase(isLoading = displayState.isSwitchingFeed)
    when {
        displayState.feedUpdateStatus is NoFeedSourcesStatus && !isEmptyCategory -> {
            SideEffect(focusArticleId) { if (focusArticleId != null) releaseFocus(focusManager, onArticleFocused) }
            Box(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                // Large text sizes can make the four actions taller than the pane.
                val scrollState = rememberScrollState()
                Column(
                    modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth().verticalScroll(scrollState),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                ) {
                    Text(
                        text = strings.noFeedsYetTitle,
                        modifier = Modifier.semantics { heading() },
                    )
                    DefaultButton(
                        onClick = feedManagementActions.onAddFeedClick,
                        modifier = Modifier.fillMaxWidth().heightIn(min = actionHeight),
                    ) {
                        Text(strings.addFeed)
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        EmptyStateLink(
                            text = strings.feedSuggestionsLink,
                            onClick = feedManagementActions.onFeedSuggestionsClick,
                        )
                        EmptyStateLink(strings.importFromOpmlButton, onClick = onImportFeedsClick)
                        EmptyStateLink(strings.syncWithAccountButton, onClick = onAccountsClick)
                    }
                }
                FeedFlowVerticalScrollbar(scrollState)
            }
        }
        switchLoadingPhase == LoadingPhase.Spinner && !isEmptyCategory -> LoadingSpinner(
            modifier = Modifier.fillMaxSize()
                .semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate },
        )
        // The phase follows the flag one frame later, so the flag decides that nothing is shown yet.
        displayState.isSwitchingFeed && !isEmptyCategory -> Unit
        isEmptyCategory || (!displayState.feedUpdateStatus.isLoading() && displayState.feedItems.isEmpty()) -> {
            // A settled empty timeline has no list to reveal into, so the request is cleared here.
            SideEffect(revealArticleId) { if (revealArticleId != null) onArticleRevealed() }
            SideEffect(focusArticleId) { if (focusArticleId != null) releaseFocus(focusManager, onArticleFocused) }
            EmptyTimeline(
                currentFilter = displayState.currentFeedFilter,
                isEmptyCategory = isEmptyCategory,
                nextFeedState = displayState.nextFeedDisplayState,
                onRefresh = feedListActions.refreshData,
                onTimeline = feedListActions.onBackToTimelineClick,
                onAddFeed = feedManagementActions.onAddFeedClick,
                onOpenDrawer = onDrawerMenuClick.takeIf { showDrawerMenu && !isDrawerOpen },
                onNext = feedListActions.onNavigateNext,
            )
        }
        else -> HomeArticleList(
            displayState = displayState,
            feedListActions = feedListActions,
            feedManagementActions = feedManagementActions,
            shareBehavior = shareBehavior,
            listState = listState,
            gridState = gridState,
            isGridLayoutAllowed = isGridLayoutAllowed,
            onGridArrangementChanged = onGridArrangementChanged,
            isGrid = isGrid,
            selectedArticleId = selectedArticleId,
            revealArticleId = revealArticleId,
            onArticleRevealed = onArticleRevealed,
            focusArticleId = focusArticleId,
            onArticleFocused = onArticleFocused,
        )
    }
}

@Composable
private fun HomeArticleList(
    displayState: HomeDisplayState,
    feedListActions: FeedListActions,
    feedManagementActions: FeedManagementActions,
    shareBehavior: ShareBehavior,
    listState: LazyListState,
    gridState: LazyStaggeredGridState,
    isGridLayoutAllowed: Boolean,
    onGridArrangementChanged: (Boolean) -> Unit,
    isGrid: Boolean,
    selectedArticleId: String?,
    revealArticleId: String?,
    onArticleRevealed: () -> Unit,
    focusArticleId: String?,
    onArticleFocused: () -> Unit,
) {
    val cardLayout = displayState.feedLayout != FeedLayout.LIST
    Box(
        modifier = Modifier.fillMaxSize().then(
            if (cardLayout) Modifier.background(articleCardContainerColor()) else Modifier,
        ),
        contentAlignment = Alignment.TopCenter,
    ) {
        val isGridArrangement = displayState.isGridLayoutEnabled && isGridLayoutAllowed && cardLayout
        val listModifier = if (isGridArrangement) {
            Modifier.fillMaxWidth()
        } else {
            Modifier.widthIn(max = listPaneMaxContentWidth).fillMaxWidth()
        }
        Column(modifier = listModifier.fillMaxHeight()) {
            val status = displayState.feedUpdateStatus
            if (status.isLoading() || status is DownloadingOlderArticlesStatus) {
                FeedLoadingProgress(displayState)
            }
            DesktopArticleList(
                selectedArticleId = selectedArticleId,
                revealArticleId = revealArticleId,
                onArticleRevealed = onArticleRevealed,
                focusArticleId = focusArticleId,
                onArticleFocused = onArticleFocused,
                feedItems = displayState.feedItems,
                nextFeedState = displayState.nextFeedDisplayState,
                feedFontSize = displayState.feedFontSizes,
                feedLayout = displayState.feedLayout,
                currentFeedFilter = displayState.currentFeedFilter,
                shareMenuLabel = shareBehavior.shareLinkTitle,
                shareCommentsMenuLabel = shareBehavior.shareCommentsTitle,
                swipeActions = displayState.swipeActions,
                onVisibleFeedItemsChanged = feedListActions.onVisibleFeedItemsChanged,
                requestMoreItems = feedListActions.requestNewData,
                onFeedItemClick = feedListActions::openAndMarkRead,
                onKeyboardArticleSelected = feedListActions.previewArticle?.let { feedListActions::previewAndMarkRead },
                onOpenInBrowser = feedListActions.openInBrowser,
                onBookmarkClick = feedListActions.updateBookmarkStatus,
                onReadStatusClick = feedListActions.updateReadStatus,
                onCommentClick = feedListActions::openAndMarkRead,
                markAllAsRead = feedListActions.markAllRead,
                onShareClick = shareBehavior.onShareClick,
                onOpenFeedSettings = feedManagementActions.onEditFeedClick,
                onOpenFeedWebsite = feedManagementActions.onOpenWebsite,
                onNavigateNext = feedListActions.onNavigateNext,
                onGridArrangementChanged = onGridArrangementChanged,
                listState = listState,
                gridState = gridState,
                contentPadding = PaddingValues(top = listPaneTopContentPadding),
                showNextFeedButton = true,
                isGridLayoutEnabled = displayState.isGridLayoutEnabled,
                isGridLayoutAllowed = isGridLayoutAllowed,
                onMarkAllAboveAsRead = feedListActions.markAllAboveAsRead,
                onMarkAllBelowAsRead = feedListActions.markAllBelowAsRead,
                markAllAsReadEnabled = feedListActions.bulkActionsEnabled,
                feedItemDisplaySettings = displayState.feedItemDisplaySettings,
                modifier = Modifier.weight(1f),
            )
        }
        if (!isGrid) {
            FeedFlowVerticalScrollbar(listState)
        }
    }
}

@Composable
private fun FeedLoadingProgress(displayState: HomeDisplayState) {
    val strings = LocalFeedFlowStrings.current
    val status = displayState.feedUpdateStatus
    val message = when {
        status is DownloadingOlderArticlesStatus -> {
            val numberFormat = NumberFormat.getIntegerInstance()
            strings.loadingOlderArticlesMessage(
                numberFormat.format(status.downloadedCount),
                numberFormat.format(status.totalCount),
            )
        }
        status.refreshedFeedCount > 0 && status.totalFeedCount > 0 ->
            strings.loadingFeedMessage("${status.refreshedFeedCount}/${status.totalFeedCount}")
        else -> strings.loadingFeedMessage("...")
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate },
        )
        Text(message)
    }
}

private fun FeedListActions.previewAndMarkRead(urlInfo: FeedItemUrlInfo) {
    if (previewArticle?.invoke(urlInfo) == true) markAsRead(FeedItemId(urlInfo.id))
}

private fun FeedListActions.openAndMarkRead(urlInfo: FeedItemUrlInfo) {
    openUrl(urlInfo)
    markAsRead(FeedItemId(urlInfo.id))
}

@Composable
private fun EmptyTimeline(
    currentFilter: FeedFilter,
    isEmptyCategory: Boolean,
    nextFeedState: NextFeedDisplayState,
    onRefresh: () -> Unit,
    onTimeline: () -> Unit,
    onAddFeed: () -> Unit,
    onOpenDrawer: (() -> Unit)?,
    onNext: () -> Unit,
) {
    val strings = LocalFeedFlowStrings.current
    val isSpecialFilter = currentFilter is FeedFilter.Read || currentFilter is FeedFilter.Bookmarks
    val actionHeight = with(LocalDensity.current) { JewelTheme.defaultTextStyle.lineHeight.toDp() } + 16.dp
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        if (isEmptyCategory) {
            Text(
                text = strings.emptyCategoryMessage,
                modifier = Modifier.semantics { heading() },
            )
            DefaultButton(onClick = onAddFeed, modifier = Modifier.heightIn(min = actionHeight)) {
                Text(strings.addFeed)
            }
        } else {
            Text(
                text = when (currentFilter) {
                    FeedFilter.Read -> strings.readArticlesEmptyScreenMessage
                    FeedFilter.Bookmarks -> strings.bookmarkedArticlesEmptyScreenMessage
                    else -> strings.emptyFeedMessage
                },
                textAlign = TextAlign.Center,
            )
            DefaultButton(
                onClick = if (isSpecialFilter) onTimeline else onRefresh,
                modifier = Modifier.heightIn(min = actionHeight),
            ) {
                Text(if (isSpecialFilter) strings.emptyScreenBackToTimeline else strings.refreshFeeds)
            }
        }
        if (onOpenDrawer != null) {
            OutlinedButton(onClick = onOpenDrawer, modifier = Modifier.heightIn(min = actionHeight)) {
                Text(strings.openAnotherFeed)
            }
        }
        if (nextFeedState is NextFeedDisplayState.NextFeedDisplayEnabledState) {
            OutlinedButton(onClick = onNext, modifier = Modifier.heightIn(min = actionHeight)) {
                Text(strings.nextFeedButton(nextFeedState.title))
            }
        }
    }
}

// Jewel's Link keeps its label on one line and clips it at large text sizes, so this one wraps.
@Composable
private fun EmptyStateLink(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .pointerHoverIcon(PointerIcon.Hand)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        color = JewelTheme.linkStyle.colors.content,
        textAlign = TextAlign.Center,
    )
}

private const val MaxNewArticlesCount = 40

// No row can take focus back from the reader here, so release it and let the window surface take it.
private fun releaseFocus(focusManager: FocusManager, onArticleFocused: () -> Unit) {
    focusManager.clearFocus(force = true)
    onArticleFocused()
}

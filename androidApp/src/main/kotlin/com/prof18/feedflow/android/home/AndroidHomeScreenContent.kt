package com.prof18.feedflow.android.home

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.prof18.feedflow.android.ui.components.ConfirmationDialog
import com.prof18.feedflow.android.ui.components.LoadingSpinner
import com.prof18.feedflow.android.ui.components.rememberLoadingPhase
import com.prof18.feedflow.android.ui.home.FeedListActions
import com.prof18.feedflow.android.ui.home.FeedManagementActions
import com.prof18.feedflow.android.ui.home.ShareBehavior
import com.prof18.feedflow.android.ui.home.components.EmptyFeedView
import com.prof18.feedflow.android.ui.home.components.NoFeedsSourceView
import com.prof18.feedflow.android.ui.home.components.ScrollToTopButton
import com.prof18.feedflow.android.ui.home.components.list.FeedList
import com.prof18.feedflow.android.ui.home.components.list.FeedListMaxContentWidth
import com.prof18.feedflow.android.ui.style.Spacing
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings
import com.prof18.feedflow.android.ui.utils.LocalReduceMotion
import com.prof18.feedflow.android.ui.utils.easedVerticalGradient
import com.prof18.feedflow.android.ui.utils.scrollToItemConditionally
import com.prof18.feedflow.core.model.DownloadingOlderArticlesStatus
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.model.FeedLayout
import com.prof18.feedflow.core.model.FeedOrder
import com.prof18.feedflow.core.model.NoFeedSourcesStatus
import com.prof18.feedflow.shared.presentation.LoadingPhase
import com.prof18.feedflow.shared.presentation.model.HomeDisplayState
import com.prof18.feedflow.shared.presentation.model.HomeViewMenuState
import com.prof18.feedflow.shared.presentation.model.markAllReadConfirmationTitle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val listTopContentPadding = 4.dp
private val feedLoaderReservedHeight = 48.dp
private val floatingToolbarHeight = 64.dp
private val scrimFeather = 24.dp

@Composable
fun AndroidHomeScreenContent(
    displayState: HomeDisplayState,
    feedListActions: FeedListActions,
    feedManagementActions: FeedManagementActions,
    shareBehavior: ShareBehavior,
    listState: LazyListState,
    snackbarHostState: SnackbarHostState,
    onSearchClick: () -> Unit,
    viewMenuState: HomeViewMenuState,
    onFeedOrderChange: (FeedOrder) -> Unit,
    onShowReadArticlesTimelineChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    gridState: LazyStaggeredGridState = rememberLazyStaggeredGridState(),
    showDrawerMenu: Boolean = false,
    isDrawerOpen: Boolean = false,
    isDrawerDocked: Boolean = false,
    onDrawerMenuClick: () -> Unit = {},
    onRefresh: () -> Unit = {},
    onBackupClick: () -> Unit = {},
    onOtherWaysToStartClick: () -> Unit = {},
    onNavigateToNextFeed: () -> Unit = { },
    revealArticleId: String? = null,
    onArticleRevealed: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val reduceMotionEnabled = LocalReduceMotion.current
    val hasFeedItems = displayState.feedItems.isNotEmpty()
    val isShowingEmptyFeed = displayState.isShowingEmptyFeed()
    var scrollToTopWhenItemsReturn by remember { mutableStateOf(isShowingEmptyFeed) }
    AcknowledgeRevealOnEmptyFeed(revealArticleId, isShowingEmptyFeed, onArticleRevealed)
    val switchLoadingPhase = rememberLoadingPhase(isLoading = displayState.isSwitchingFeed)
    ScrollToTopOnFeedSwitch(displayState.switchId, listState, gridState)
    var isGridArrangement by remember { mutableStateOf(false) }
    val markAllReadWithConfirmation = rememberMarkAllReadWithConfirmation(
        feedFilter = displayState.currentFeedFilter,
        onMarkAllRead = feedListActions.markAllRead,
    )

    @Suppress("MagicNumber")
    val showScrollToTopButton by remember(hasFeedItems) {
        derivedStateOf {
            shouldShowScrollToTopButton(
                hasFeedItems = hasFeedItems,
                isGridArrangement = isGridArrangement,
                listState = listState,
                gridState = gridState,
            )
        }
    }

    SideEffect(showScrollToTopButton) {
        feedListActions.onScrolledAwayFromTopChanged(showScrollToTopButton)
    }

    LaunchedEffect(isShowingEmptyFeed, hasFeedItems) {
        when {
            isShowingEmptyFeed -> scrollToTopWhenItemsReturn = true
            hasFeedItems && scrollToTopWhenItemsReturn -> {
                scrollFeedToTop(
                    isGridArrangement = isGridArrangement,
                    listState = listState,
                    gridState = gridState,
                    reduceMotionEnabled = reduceMotionEnabled,
                )
                scrollToTopWhenItemsReturn = false
            }
        }
    }

    val contentContainerColor = displayState.feedLayout.contentContainerColor()

    Scaffold(
        modifier = modifier,
        containerColor = contentContainerColor,
        snackbarHost = {
            SnackbarHost(snackbarHostState) { data ->
                val dismissState = rememberSwipeToDismissBoxState(
                    confirmValueChange = { value ->
                        if (value != SwipeToDismissBoxValue.Settled) {
                            data.dismiss()
                        }
                        true
                    },
                )

                SwipeToDismissBox(
                    state = dismissState,
                    backgroundContent = {},
                    content = { Snackbar(data) },
                )
            }
        },
        floatingActionButton = {
            ScrollToTopButton(
                visible = showScrollToTopButton,
                onClick = {
                    scope.launch {
                        scrollFeedToTop(
                            isGridArrangement = isGridArrangement,
                            listState = listState,
                            gridState = gridState,
                            reduceMotionEnabled = reduceMotionEnabled,
                        )
                    }
                },
                containerColor = homeFloatingToolbarContainerColor(),
                contentColor = MaterialTheme.colorScheme.onSurface,
                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 6.dp),
                border = homeFloatingToolbarBorder(),
            )
        },
    ) { innerPadding ->
        val layoutDir = LocalLayoutDirection.current
        val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() +
            floatingToolbarHeight +
            FloatingToolbarDefaults.ScreenOffset

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(contentContainerColor)
                .padding(start = innerPadding.calculateLeftPadding(layoutDir))
                .padding(end = innerPadding.calculateRightPadding(layoutDir)),
        ) {
            when {
                displayState.feedUpdateStatus is NoFeedSourcesStatus -> NoFeedsSourceView(
                    modifier = Modifier.padding(top = topInset),
                    onAddFeedClick = feedManagementActions.onAddFeedClick,
                    onOtherWaysToStartClick = onOtherWaysToStartClick,
                )

                switchLoadingPhase == LoadingPhase.Spinner -> LoadingSpinner(modifier = Modifier.fillMaxSize())

                // The phase follows the flag one frame later, so the flag decides that nothing is shown yet.
                displayState.isSwitchingFeed -> Unit

                isShowingEmptyFeed -> EmptyFeedView(
                    modifier = Modifier.padding(top = topInset),
                    currentFeedFilter = displayState.currentFeedFilter,
                    onReloadClick = onRefresh,
                    onBackToTimelineClick = feedListActions.onBackToTimelineClick,
                    onOpenDrawerClick = onDrawerMenuClick,
                    isDrawerVisible = showDrawerMenu,
                    nextFeedState = displayState.nextFeedDisplayState,
                    onNavigateNext = onNavigateToNextFeed,
                )

                else -> {
                    val pullToRefreshState = rememberPullToRefreshState()
                    val isRefreshing = displayState.feedUpdateStatus.isLoading()
                    val reserveLoaderSpace = rememberReserveLoaderSpace(
                        isPillVisible = isRefreshing ||
                            displayState.feedUpdateStatus is DownloadingOlderArticlesStatus,
                        isAwayFromTop = showScrollToTopButton,
                    )
                    PullToRefreshBox(
                        modifier = Modifier.fillMaxSize(),
                        state = pullToRefreshState,
                        isRefreshing = isRefreshing,
                        onRefresh = onRefresh,
                        indicator = {
                            PullToRefreshIndicator(
                                state = pullToRefreshState,
                                isRefreshing = isRefreshing,
                                topInset = topInset,
                            )
                        },
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            val feedListTopPadding by animateDpAsState(
                                targetValue = topInset + listTopContentPadding +
                                    if (reserveLoaderSpace) feedLoaderReservedHeight else 0.dp,
                                animationSpec = if (reduceMotionEnabled) {
                                    snap()
                                } else {
                                    tween(durationMillis = 350, easing = FastOutSlowInEasing)
                                },
                                label = "feedListTopPadding",
                            )

                            if (displayState.feedItems.isEmpty() && isRefreshing) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.fillMaxSize(),
                                ) {
                                    CircularProgressIndicator()
                                }
                            } else {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.TopCenter,
                                ) {
                                    val feedListWidthModifier = displayState.feedLayout.feedListWidthModifier(
                                        isGridLayoutEnabled = displayState.isGridLayoutEnabled,
                                    )

                                    Box(
                                        modifier = feedListWidthModifier.fillMaxHeight(),
                                    ) {
                                        FeedList(
                                            modifier = Modifier.fillMaxSize(),
                                            feedItems = displayState.feedItems,
                                            revealArticleId = revealArticleId,
                                            onArticleRevealed = onArticleRevealed,
                                            listState = listState,
                                            gridState = gridState,
                                            contentPadding = PaddingValues(top = feedListTopPadding),
                                            feedFontSize = displayState.feedFontSizes,
                                            nextFeedState = displayState.nextFeedDisplayState,
                                            shareCommentsMenuLabel = shareBehavior.shareCommentsTitle,
                                            shareMenuLabel = shareBehavior.shareLinkTitle,
                                            currentFeedFilter = displayState.currentFeedFilter,
                                            swipeActions = displayState.swipeActions,
                                            requestMoreItems = feedListActions.requestNewData,
                                            onGridArrangementChanged = { isGridArrangement = it },
                                            onFeedItemClick = { feedInfo ->
                                                feedListActions.openUrl(feedInfo)
                                                feedListActions.markAsRead(FeedItemId(feedInfo.id))
                                            },
                                            onOpenInBrowser = feedListActions.openInBrowser,
                                            onBookmarkClick = feedListActions.updateBookmarkStatus,
                                            onReadStatusClick = feedListActions.updateReadStatus,
                                            onCommentClick = { feedInfo ->
                                                feedListActions.openUrl(feedInfo)
                                                feedListActions.markAsRead(FeedItemId(feedInfo.id))
                                            },
                                            onVisibleFeedItemsChanged = feedListActions.onVisibleFeedItemsChanged,
                                            markAllAsRead = markAllReadWithConfirmation,
                                            onShareClick = shareBehavior.onShareClick,
                                            onOpenFeedSettings = feedManagementActions.onEditFeedClick,
                                            onOpenFeedWebsite = feedManagementActions.onOpenWebsite,
                                            feedLayout = displayState.feedLayout,
                                            isGridLayoutEnabled = displayState.isGridLayoutEnabled,
                                            onMarkAllAboveAsRead = feedListActions.markAllAboveAsRead,
                                            onMarkAllBelowAsRead = feedListActions.markAllBelowAsRead,
                                            onNavigateNext = { onNavigateToNextFeed() },
                                            feedItemDisplaySettings = displayState.feedItemDisplaySettings,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(topInset + scrimFeather)
                    .zIndex(zIndex = 0.5f)
                    .background(
                        Brush.easedVerticalGradient(
                            colors = listOf(
                                contentContainerColor,
                                Color.Transparent,
                            ),
                        ),
                    ),
            )

            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .zIndex(zIndex = 0.75f)
                    .padding(horizontal = Spacing.regular)
                    .padding(top = topInset + Spacing.small),
                contentAlignment = Alignment.TopCenter,
            ) {
                FeedRefreshPill(
                    loadingState = displayState.feedUpdateStatus,
                    pendingNewArticlesCount = displayState.pendingNewArticlesCount,
                )
                NewArticlesPill(
                    count = displayState.pendingNewArticlesCount,
                    loadingState = displayState.feedUpdateStatus,
                    onClick = {
                        scope.launch {
                            scrollFeedToTop(
                                isGridArrangement = isGridArrangement,
                                listState = listState,
                                gridState = gridState,
                                reduceMotionEnabled = reduceMotionEnabled,
                            )
                            feedListActions.onShowNewArticlesClick()
                        }
                    },
                )
            }

            HomeFloatingToolbar(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .zIndex(1f),
                displayState = displayState,
                showDrawerMenu = showDrawerMenu,
                isDrawerOpen = isDrawerOpen,
                isDrawerDocked = isDrawerDocked,
                onDrawerMenuClick = onDrawerMenuClick,
                onSearchClick = onSearchClick,
                onMarkAllReadClicked = feedListActions.markAllRead,
                onClearOldArticlesClicked = feedListActions.onClearOldArticlesClicked,
                onEditFeedClick = feedManagementActions.onEditFeedClick,
                onRefreshClick = onRefresh,
                onBackupClick = onBackupClick,
                viewMenuState = viewMenuState,
                onFeedOrderChange = onFeedOrderChange,
                onShowReadArticlesTimelineChange = onShowReadArticlesTimelineChange,
            )
        }
    }
}

private fun HomeDisplayState.isShowingEmptyFeed(): Boolean =
    feedUpdateStatus !is NoFeedSourcesStatus &&
        !feedUpdateStatus.isLoading() &&
        !isSwitchingFeed &&
        feedItems.isEmpty()

// Another feed opens at its first article. The switch the position belongs to is saved with it, so coming back
// from the reader keeps the position, and a feed opened from a link while Home was hidden does not.
@Composable
private fun ScrollToTopOnFeedSwitch(
    switchId: Int,
    listState: LazyListState,
    gridState: LazyStaggeredGridState,
) {
    var scrolledSwitchId by rememberSaveable { mutableIntStateOf(switchId) }
    SideEffect(switchId) {
        if (scrolledSwitchId != switchId) {
            scrolledSwitchId = switchId
            listState.requestScrollToItem(0)
            gridState.requestScrollToItem(0)
        }
    }
}

@Composable
internal fun rememberMarkAllReadWithConfirmation(
    feedFilter: FeedFilter,
    onMarkAllRead: (FeedFilter) -> Unit,
): () -> Unit {
    var showMarkAllReadDialog by remember(feedFilter) { mutableStateOf(false) }
    if (showMarkAllReadDialog) {
        val strings = LocalFeedFlowStrings.current
        ConfirmationDialog(
            title = strings.markAllReadConfirmationTitle(feedFilter),
            message = strings.markAllReadConfirmationMessage,
            onConfirm = { onMarkAllRead(feedFilter) },
            onDismiss = { showMarkAllReadDialog = false },
            confirmButtonText = strings.menuMarkAsRead,
            confirmButtonTestTag = HomeToolbarE2eIds.MARK_ALL_READ_CONFIRM_BUTTON,
        )
    }
    return remember(feedFilter) { { showMarkAllReadDialog = true } }
}

// Removing the loader space while scrolled away would shift the whole list,
// so keep it until the user is back at the top.
@Composable
private fun rememberReserveLoaderSpace(
    isPillVisible: Boolean,
    isAwayFromTop: Boolean,
): Boolean {
    var isLoaderSpaceKept by remember { mutableStateOf(false) }
    val reserveLoaderSpace = isPillVisible || (isLoaderSpaceKept && isAwayFromTop)
    SideEffect(reserveLoaderSpace) {
        isLoaderSpaceKept = reserveLoaderSpace
    }
    return reserveLoaderSpace
}

@Composable
private fun BoxScope.PullToRefreshIndicator(
    state: PullToRefreshState,
    isRefreshing: Boolean,
    topInset: Dp,
) {
    // While a refresh is running the floating pill already reports the progress,
    // so the spinner would only duplicate it. When the refresh ends the box retracts
    // the indicator, so keep it hidden until it is fully gone.
    var isRetractingAfterRefresh by remember { mutableStateOf(false) }
    LaunchedEffect(isRefreshing) {
        if (isRefreshing) {
            isRetractingAfterRefresh = true
        } else if (isRetractingAfterRefresh) {
            snapshotFlow { state.distanceFraction }.first { it == 0f }
            isRetractingAfterRefresh = false
        }
    }
    if (isRefreshing || isRetractingAfterRefresh) {
        return
    }
    PullToRefreshDefaults.Indicator(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .padding(top = topInset),
        state = state,
        isRefreshing = false,
    )
}

private fun FeedLayout.isCardStyleLayout(): Boolean = when (this) {
    FeedLayout.CARD,
    FeedLayout.BIG_IMAGE,
    FeedLayout.GRID,
    -> true
    FeedLayout.LIST -> false
}

@Composable
private fun FeedLayout.contentContainerColor(): Color =
    if (isCardStyleLayout()) {
        MaterialTheme.colorScheme.surfaceContainer
    } else {
        MaterialTheme.colorScheme.surface
    }

private fun FeedLayout.feedListWidthModifier(isGridLayoutEnabled: Boolean): Modifier =
    if (isGridLayoutEnabled && isCardStyleLayout()) {
        Modifier.fillMaxWidth()
    } else {
        Modifier
            .widthIn(max = FeedListMaxContentWidth)
            .fillMaxWidth()
    }

@Composable
private fun AcknowledgeRevealOnEmptyFeed(
    revealArticleId: String?,
    isShowingEmptyFeed: Boolean,
    onArticleRevealed: () -> Unit,
) {
    // A settled empty timeline has no list to reveal into, so the request is cleared here.
    SideEffect(revealArticleId, isShowingEmptyFeed) {
        if (revealArticleId != null && isShowingEmptyFeed) onArticleRevealed()
    }
}

// The list states keep their last position while the empty view replaces the list.
private fun shouldShowScrollToTopButton(
    hasFeedItems: Boolean,
    isGridArrangement: Boolean,
    listState: LazyListState,
    gridState: LazyStaggeredGridState,
): Boolean =
    if (!hasFeedItems) {
        false
    } else if (isGridArrangement) {
        gridState.firstVisibleItemIndex > 1
    } else {
        listState.firstVisibleItemIndex > 1
    }

private suspend fun scrollFeedToTop(
    isGridArrangement: Boolean,
    listState: LazyListState,
    gridState: LazyStaggeredGridState,
    reduceMotionEnabled: Boolean,
) {
    if (isGridArrangement) {
        gridState.scrollToItemConditionally(0, reduceMotionEnabled = reduceMotionEnabled)
    } else {
        listState.scrollToItemConditionally(0, reduceMotionEnabled = reduceMotionEnabled)
    }
}

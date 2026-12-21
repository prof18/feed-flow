package com.prof18.feedflow.desktop.home

import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedItemUrlInfo
import com.prof18.feedflow.core.model.FeedOperation
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.isReaderMode
import com.prof18.feedflow.core.model.resolveArticleOpenMode
import com.prof18.feedflow.desktop.BrowserManager
import com.prof18.feedflow.desktop.di.DI
import com.prof18.feedflow.desktop.main.LocalDesktopMenuCommands
import com.prof18.feedflow.desktop.reaadermode.ReaderFocus
import com.prof18.feedflow.desktop.search.SearchScreen
import com.prof18.feedflow.desktop.ui.DesktopFeedbackDuration
import com.prof18.feedflow.desktop.ui.DesktopFeedbackState
import com.prof18.feedflow.desktop.ui.DesktopFeedbackTone
import com.prof18.feedflow.desktop.ui.FeedListActions
import com.prof18.feedflow.desktop.ui.FeedManagementActions
import com.prof18.feedflow.desktop.ui.LocalFeedFlowStrings
import com.prof18.feedflow.desktop.ui.LocalReduceMotion
import com.prof18.feedflow.desktop.ui.ShareBehavior
import com.prof18.feedflow.desktop.ui.components.DesktopLoadingOperationOverlay
import com.prof18.feedflow.desktop.ui.components.MarkAllReadDialog
import com.prof18.feedflow.desktop.ui.desktopExternalLinkAction
import com.prof18.feedflow.desktop.ui.scrollToItemConditionally
import com.prof18.feedflow.desktop.utils.copyToClipboard
import com.prof18.feedflow.desktop.utils.openUriSafely
import com.prof18.feedflow.i18n.FeedFlowStrings
import com.prof18.feedflow.shared.data.DesktopHomeSettingsRepository
import com.prof18.feedflow.shared.presentation.ChangeFeedCategoryViewModel
import com.prof18.feedflow.shared.presentation.HomeViewModel
import com.prof18.feedflow.shared.presentation.ReaderModeViewModel
import com.prof18.feedflow.shared.presentation.model.ArticleListSource
import com.prof18.feedflow.shared.presentation.model.HomeDisplayState
import com.prof18.feedflow.shared.presentation.model.NextFeedDisplayState
import com.prof18.feedflow.shared.presentation.model.NextFeedPreviewState
import com.prof18.feedflow.shared.presentation.model.NextFeedPreviewState.NextFeedPreviewDisabledState
import com.prof18.feedflow.shared.presentation.model.NextFeedPreviewState.NextFeedPreviewEnabledState
import com.prof18.feedflow.shared.presentation.model.UIErrorState
import com.prof18.feedflow.shared.presentation.model.UnreadCount
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import com.prof18.feedflow.core.model.DatabaseError as DatabaseErrorCode

@Composable
internal fun HomeScreen(
    homeViewModel: HomeViewModel,
    listStateStore: DesktopHomeListStateStore,
    snackbarHostState: DesktopFeedbackState,
    onImportFeedsClick: () -> Unit,
    onSearchClick: () -> Unit,
    onAccountsClick: () -> Unit,
    navigateToReaderMode: (FeedItemUrlInfo) -> Unit,
    onAddFeedClick: () -> Unit,
    onEditFeedClick: (FeedSource) -> Unit,
    onFeedSuggestionsClick: () -> Unit = {},
    listFocusArticleId: () -> String? = { null },
    onListFocusArticleIdChange: (String?) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val changeFeedCategoryViewModel = koinViewModel<ChangeFeedCategoryViewModel>()
    val homeSettingsRepository = remember { DI.koin.get<DesktopHomeSettingsRepository>() }
    val isMultiPaneLayoutEnabled by homeSettingsRepository.isMultiPaneLayoutEnabledFlow.collectAsState()
    val listState = listStateStore.getListState(isMultiPaneLayoutEnabled)
    val gridState = rememberLazyStaggeredGridState()

    val loadingState by homeViewModel.loadingState.collectAsState()
    val feedListState by homeViewModel.feedListState.collectAsState()
    val currentFeedFilter = feedListState.feedFilter
    SideEffect(feedListState.switchId) {
        if (listStateStore.scrollToTopOnFeedSwitch(feedListState.switchId)) gridState.requestScrollToItem(0)
    }
    val navDrawerState by homeViewModel.navDrawerState.collectAsState()
    val unreadCount by homeViewModel.unreadCountFlow.collectAsState(initial = UnreadCount(switchId = 0, count = 0))
    val isUnreadCountHidden by homeViewModel.isUnreadCountHidden.collectAsState()
    val feedFontSizes by homeViewModel.feedFontSizeState.collectAsState()
    val swipeActions by homeViewModel.swipeActions.collectAsState()
    val feedOperation by homeViewModel.feedOperationState.collectAsState()
    val feedLayout by homeViewModel.feedLayout.collectAsState()
    val isGridLayoutEnabled by homeViewModel.isGridLayoutEnabled.collectAsState()
    val feedItemDisplaySettings by homeViewModel.feedItemDisplaySettings.collectAsState()
    val nextFeedPreviewState by homeViewModel.nextFeedPreviewState.collectAsState()
    val refreshTrigger by homeViewModel.refreshTriggerState.collectAsState()
    val pendingNewArticlesCount by homeViewModel.pendingNewArticlesState.collectAsState()
    val commands = desktopWorkspaceCommandAvailability(loadingState, feedOperation)

    val readerModeViewModel = koinViewModel<ReaderModeViewModel>()
    val currentReaderArticle by readerModeViewModel.currentArticleState.collectAsState()
    val articleReveal by readerModeViewModel.articleRevealState.collectAsState()
    val timelineRevealId = articleReveal?.takeIf { it.source == ArticleListSource.TIMELINE }?.articleId
    val searchRevealId = articleReveal?.takeIf { it.source == ArticleListSource.SEARCH }?.articleId
    val onArticleRevealed: () -> Unit = { articleReveal?.let(readerModeViewModel::onArticleRevealed) }

    val browserManager = DI.koin.get<BrowserManager>()
    val strings = LocalFeedFlowStrings.current
    val currentErrorStrings by rememberUpdatedState(strings)
    val currentOnAccountsClick by rememberUpdatedState(onAccountsClick)
    val uriHandler = LocalUriHandler.current
    fun showBrowserLaunchError() {
        scope.launch {
            snackbarHostState.showFeedback(
                message = strings.browserLaunchError,
                duration = DesktopFeedbackDuration.Short,
                tone = DesktopFeedbackTone.Error,
            )
        }
    }

    if (feedOperation != FeedOperation.None) {
        DesktopLoadingOperationOverlay(feedOperation)
    }

    LaunchedEffect(homeViewModel, snackbarHostState) {
        homeViewModel.errorState.collect { errorState ->
            showHomeError(
                errorState = errorState,
                state = snackbarHostState,
                strings = currentErrorStrings,
                onRetryRefresh = desktopWorkspaceAction(
                    DesktopWorkspaceCommand.Refresh,
                    homeViewModel::desktopWorkspaceCommandAvailability,
                    homeViewModel::refreshFeeds,
                ),
                onOpenAccounts = { currentOnAccountsClick() },
            )
        }
    }

    val homeDisplayState = remember(
        feedListState,
        navDrawerState,
        unreadCount,
        isUnreadCountHidden,
        loadingState,
        feedFontSizes,
        swipeActions,
        feedLayout,
        isGridLayoutEnabled,
        nextFeedPreviewState,
        strings,
        feedItemDisplaySettings,
    ) {
        HomeDisplayState(
            feedItems = feedListState.items,
            navDrawerState = navDrawerState,
            unReadCount = unreadCount.countFor(feedListState),
            isUnreadCountHidden = isUnreadCountHidden,
            feedUpdateStatus = loadingState,
            feedFontSizes = feedFontSizes,
            currentFeedFilter = currentFeedFilter,
            swipeActions = swipeActions,
            feedLayout = feedLayout,
            isGridLayoutEnabled = isGridLayoutEnabled,
            nextFeedDisplayState = nextFeedPreviewState.asDisplayState(strings.noCategory),
            feedItemDisplaySettings = feedItemDisplaySettings,
            isSwitchingFeed = feedListState.isSwitchingFeed,
            switchId = feedListState.switchId,
        )
    }

    // The article last opened with the list's arrow keys; the reader leaves focus in the list for it.
    var previewedArticleId by remember { mutableStateOf<String?>(null) }
    // Bumped on every click or Enter, so the reader takes focus even for the article already open.
    var readerFocusRequest by remember { mutableIntStateOf(0) }
    val openReaderArticle: (FeedItemUrlInfo) -> Unit = remember(readerModeViewModel) {
        { urlInfo ->
            previewedArticleId = null
            readerFocusRequest++
            readerModeViewModel.loadReaderContent(urlInfo)
        }
    }
    val previewReaderArticle: (FeedItemUrlInfo) -> Boolean = remember(readerModeViewModel, browserManager) {
        { urlInfo ->
            val opensInReader = urlInfo.resolveArticleOpenMode(browserManager.getArticleOpenMode()).isReaderMode()
            if (opensInReader) {
                previewedArticleId = urlInfo.id
                readerModeViewModel.loadReaderContent(urlInfo)
            }
            opensInReader
        }
    }
    val resetReaderArticle: () -> Unit = remember(readerModeViewModel) {
        readerModeViewModel::resetState
    }

    val reduceMotionEnabled = LocalReduceMotion.current
    var inlineSearch by rememberSaveable { mutableStateOf(false) }
    val startSearch: () -> Unit = {
        if (isMultiPaneLayoutEnabled) inlineSearch = true else onSearchClick()
    }
    val menuCommands = LocalDesktopMenuCommands.current
    val latestSearch by rememberUpdatedState(startSearch)
    DisposableEffect(menuCommands) {
        menuCommands.search = { latestSearch() }
        onDispose { menuCommands.search = null }
    }

    var isNewArticlesRefreshPending by remember { mutableStateOf(false) }
    val onShowNewArticlesClicked: () -> Unit = remember(homeViewModel) {
        {
            isNewArticlesRefreshPending = true
            homeViewModel.onShowNewArticlesClicked()
        }
    }

    RefreshScrollEffect(refreshTrigger) {
        val fromNewArticles = isNewArticlesRefreshPending
        isNewArticlesRefreshPending = false
        val scrollToTop = shouldScrollToTopOnRefresh(
            isMultiPane = isMultiPaneLayoutEnabled,
            isReaderOpen = currentReaderArticle != null,
            fromNewArticles = fromNewArticles,
        )
        if (!scrollToTop) return@RefreshScrollEffect
        if (isGridLayoutEnabled && !isMultiPaneLayoutEnabled) {
            gridState.scrollToItemConditionally(0, reduceMotionEnabled = reduceMotionEnabled)
        } else {
            listState.scrollToItemConditionally(0, reduceMotionEnabled = reduceMotionEnabled)
        }
    }

    var pendingMarkAllReadFilter by remember(currentFeedFilter) { mutableStateOf<FeedFilter?>(null) }
    val feedListActions = remember(
        homeViewModel,
        currentFeedFilter,
        resetReaderArticle,
        browserManager,
        uriHandler,
        isMultiPaneLayoutEnabled,
        openReaderArticle,
        previewReaderArticle,
        navigateToReaderMode,
        scope,
        snackbarHostState,
        strings,
        listState,
        commands,
    ) {
        FeedListActions(
            onClearOldArticlesClicked = desktopWorkspaceAction(
                DesktopWorkspaceCommand.BulkAction,
                homeViewModel::desktopWorkspaceCommandAvailability,
            ) { homeViewModel.deleteOldFeedItems(currentFeedFilter) },
            onDeleteDatabaseClick = desktopWorkspaceAction(
                DesktopWorkspaceCommand.BulkAction,
                homeViewModel::desktopWorkspaceCommandAvailability,
                homeViewModel::deleteAllFeeds,
            ),
            refreshData = desktopWorkspaceAction(
                DesktopWorkspaceCommand.Refresh,
                homeViewModel::desktopWorkspaceCommandAvailability,
                homeViewModel::refreshFeeds,
            ),
            requestNewData = { homeViewModel.requestNewFeedsPage() },
            markAllRead = { pendingMarkAllReadFilter = currentFeedFilter },
            onBackToTimelineClick = {
                resetReaderArticle()
                homeViewModel.onFeedFilterSelected(FeedFilter.Timeline)
            },
            onVisibleFeedItemsChanged = homeViewModel::onVisibleFeedItemsChanged,
            markAsRead = { feedItemId -> homeViewModel.markAsRead(feedItemId.id) },
            openUrl = { feedItemUrlInfo ->
                handleOpenUrlForDesktop(
                    feedItemUrlInfo = feedItemUrlInfo,
                    browserManager = browserManager,
                    uriHandler = uriHandler,
                    onOpenReaderArticle = if (isMultiPaneLayoutEnabled) {
                        openReaderArticle
                    } else {
                        navigateToReaderMode
                    },
                    onBrowserError = ::showBrowserLaunchError,
                )
            },
            openInBrowser = { feedItemUrlInfo ->
                if (!uriHandler.openUriSafely(feedItemUrlInfo.url)) {
                    showBrowserLaunchError()
                }
            },
            updateBookmarkStatus = { feedItemId, isBookmarked ->
                homeViewModel.updateBookmarkStatus(feedItemId, isBookmarked)
            },
            updateReadStatus = { feedItemId, isRead -> homeViewModel.updateReadStatus(feedItemId, isRead) },
            markAllAboveAsRead = { feedItemId -> homeViewModel.markAllAboveAsRead(feedItemId) },
            markAllBelowAsRead = { feedItemId -> homeViewModel.markAllBelowAsRead(feedItemId) },
            onNavigateNext = {
                scope.launch { listState.scrollToItem(0) }
                homeViewModel.onNavigateToNextFeed()
            },
            previewArticle = previewReaderArticle.takeIf { isMultiPaneLayoutEnabled },
            refreshEnabled = commands.refreshEnabled,
            bulkActionsEnabled = commands.bulkActionsEnabled,
        )
    }

    val feedManagementActions = remember(
        homeViewModel,
        resetReaderArticle,
        onAddFeedClick,
        onFeedSuggestionsClick,
        onImportFeedsClick,
        onEditFeedClick,
        changeFeedCategoryViewModel,
        uriHandler,
        scope,
        snackbarHostState,
        strings,
    ) {
        FeedManagementActions(
            onAddFeedClick = onAddFeedClick,
            onFeedFilterSelected = { feedFilter ->
                resetReaderArticle()
                homeViewModel.onFeedFilterSelected(feedFilter)
            },
            onEditFeedClick = onEditFeedClick,
            onDeleteFeedSourceClick = { feedSource -> homeViewModel.deleteFeedSource(feedSource) },
            onPinFeedClick = { feedSource -> homeViewModel.toggleFeedPin(feedSource) },
            onEditCategoryClick = { categoryId, newName -> homeViewModel.updateCategoryName(categoryId, newName) },
            validateCategoryName = homeViewModel::validateCategoryName,
            onDeleteCategoryClick = { categoryId -> homeViewModel.deleteCategory(categoryId) },
            onAddCategoryClick = { categoryName -> changeFeedCategoryViewModel.createCategory(categoryName) },
            onOpenWebsite = desktopExternalLinkAction(uriHandler, ::showBrowserLaunchError),
            onMoveFeedSourcesToCategory = { feedSources, category ->
                changeFeedCategoryViewModel.moveFeedSourcesToCategory(feedSources, category)
            },
            onDeleteAllFeedsInCategoryClick = { feedSources ->
                homeViewModel.deleteAllFeedsInCategory(feedSources)
            },
            onDeleteAllFeedsInCategoryByIdClick = { categoryId ->
                homeViewModel.deleteAllFeedsInCategory(categoryId)
            },
            onReorderPinnedFeedSources = { feedSources ->
                homeViewModel.reorderPinnedFeedSources(feedSources)
            },
            onReorderCategories = { categoryWrappers ->
                homeViewModel.reorderCategories(categoryWrappers)
            },
            onReorderFeedSources = { feedSources ->
                homeViewModel.reorderFeedSources(feedSources)
            },
            onMarkAllReadForFeedSourceClick = { feedSource ->
                homeViewModel.markAllReadForFeedSource(feedSource)
            },
            onMarkAllReadForCategoryClick = { category ->
                homeViewModel.markAllReadForCategory(category)
            },
            onMarkAllReadForUncategorizedClick = { homeViewModel.markAllRead(FeedFilter.Uncategorized) },
            onFeedSuggestionsClick = onFeedSuggestionsClick,
            onImportFeedsClick = onImportFeedsClick,
        )
    }

    val shareBehavior = remember(scope, snackbarHostState, strings) {
        ShareBehavior(
            onShareClick = { urlTitle ->
                copyToClipboard(urlTitle.url)
                scope.launch {
                    snackbarHostState.showFeedback(
                        message = strings.linkCopiedSuccess,
                        tone = DesktopFeedbackTone.Success,
                    )
                }
            },
            shareLinkTitle = strings.menuCopyLink,
            shareCommentsTitle = strings.menuCopyLinkComments,
        )
    }

    MarkAllReadDialog(
        feedFilter = pendingMarkAllReadFilter,
        onDismiss = { pendingMarkAllReadFilter = null },
        onConfirm = { filter ->
            desktopWorkspaceAction(
                DesktopWorkspaceCommand.BulkAction,
                homeViewModel::desktopWorkspaceCommandAvailability,
            ) { homeViewModel.markAllRead(filter) }()
        },
    )

    if (isMultiPaneLayoutEnabled) {
        DesktopHomeScaffold(
            listState = listState,
            gridState = gridState,
            onSearchClick = startSearch,
            searchContent = if (inlineSearch) {
                {
                    SearchScreen(
                        navigateBack = { inlineSearch = false },
                        navigateToReaderMode = openReaderArticle,
                        navigateToEditFeed = onEditFeedClick,
                        revealArticleId = searchRevealId,
                        onArticleRevealed = onArticleRevealed,
                    )
                }
            } else {
                null
            },
            pendingNewArticlesCount = pendingNewArticlesCount,
            onShowNewArticlesClicked = onShowNewArticlesClicked,
            displayState = homeDisplayState,
            feedListActions = feedListActions,
            feedManagementActions = feedManagementActions,
            snackbarHostState = snackbarHostState,
            shareBehavior = shareBehavior,
            onImportFeedsClick = onImportFeedsClick,
            currentReaderArticle = currentReaderArticle,
            readerFocus = ReaderFocus(keepOutFor = previewedArticleId, request = readerFocusRequest),
            onReaderClosed = { readerModeViewModel.resetState() },
            onAccountsClick = onAccountsClick,
            revealArticleId = timelineRevealId,
            onArticleRevealed = onArticleRevealed,
            listFocusArticleId = listFocusArticleId(),
            onListFocusArticleIdChange = onListFocusArticleIdChange,
        )
    } else {
        DesktopSinglePaneHomeScaffold(
            listState = listState,
            gridState = gridState,
            onSearchClick = onSearchClick,
            pendingNewArticlesCount = pendingNewArticlesCount,
            onShowNewArticlesClicked = onShowNewArticlesClicked,
            displayState = homeDisplayState,
            feedListActions = feedListActions,
            feedManagementActions = feedManagementActions,
            snackbarHostState = snackbarHostState,
            shareBehavior = shareBehavior,
            onImportFeedsClick = onImportFeedsClick,
            onAccountsClick = onAccountsClick,
            revealArticleId = timelineRevealId,
            onArticleRevealed = onArticleRevealed,
            listFocusArticleId = listFocusArticleId(),
            onListFocusArticleIdChange = onListFocusArticleIdChange,
        )
    }
}

private fun handleOpenUrlForDesktop(
    feedItemUrlInfo: FeedItemUrlInfo,
    browserManager: BrowserManager,
    uriHandler: UriHandler,
    onOpenReaderArticle: (FeedItemUrlInfo) -> Unit,
    onBrowserError: () -> Unit,
) {
    fun openUri(url: String) {
        if (!uriHandler.openUriSafely(url)) {
            onBrowserError()
        }
    }

    val openMode = feedItemUrlInfo.resolveArticleOpenMode(browserManager.getArticleOpenMode())
    when {
        openMode.isReaderMode() -> {
            onOpenReaderArticle(feedItemUrlInfo)
        }

        else -> {
            openUri(feedItemUrlInfo.url)
        }
    }
}

private fun NextFeedPreviewState.asDisplayState(noCategory: String): NextFeedDisplayState = when (this) {
    is NextFeedPreviewDisabledState -> NextFeedDisplayState.NextFeedDisplayDisabledState
    is NextFeedPreviewEnabledState -> NextFeedDisplayState.NextFeedDisplayEnabledState(this.title ?: noCategory)
}

private suspend fun showHomeError(
    errorState: UIErrorState,
    state: DesktopFeedbackState,
    strings: FeedFlowStrings,
    onRetryRefresh: () -> Unit,
    onOpenAccounts: () -> Unit,
) {
    when (errorState) {
        is UIErrorState.DatabaseError -> {
            state.showFeedback(
                message = if (errorState.errorCode == DatabaseErrorCode.SaveFailed) {
                    strings.databaseSaveError(errorState.errorCode.code)
                } else {
                    strings.databaseError(errorState.errorCode.code)
                },
                duration = DesktopFeedbackDuration.Short,
                tone = DesktopFeedbackTone.Error,
            )
        }

        is UIErrorState.SyncError -> {
            showDesktopSyncFailureFeedback(
                state = state,
                errorCode = errorState.errorCode,
                strings = strings,
                onRetryRefresh = onRetryRefresh,
                onOpenAccounts = onOpenAccounts,
            )
        }

        is UIErrorState.DeleteFeedSourceError -> {
            state.showFeedback(
                message = strings.deleteFeedSourceError,
                duration = DesktopFeedbackDuration.Short,
                tone = DesktopFeedbackTone.Error,
            )
        }

        is UIErrorState.Offline -> {
            state.showFeedback(
                message = strings.offlineRefreshMessage,
                duration = DesktopFeedbackDuration.Short,
                tone = DesktopFeedbackTone.Error,
            )
        }
    }
}

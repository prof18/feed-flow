package com.prof18.feedflow.android.home

import android.content.Context
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.core.layout.WindowSizeClass
import com.prof18.feedflow.android.BrowserManager
import com.prof18.feedflow.android.categoryselection.EditCategorySheet
import com.prof18.feedflow.android.components.rememberConfirmedBookmarkAction
import com.prof18.feedflow.android.openShareSheet
import com.prof18.feedflow.android.ui.home.FeedListActions
import com.prof18.feedflow.android.ui.home.FeedManagementActions
import com.prof18.feedflow.android.ui.home.ShareBehavior
import com.prof18.feedflow.android.ui.home.components.LoadingOperationDialog
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings
import com.prof18.feedflow.core.model.ArticleOpenMode
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedItemUrlInfo
import com.prof18.feedflow.core.model.FeedOperation
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.isReaderMode
import com.prof18.feedflow.core.model.resolveArticleOpenMode
import com.prof18.feedflow.core.utils.BrowserResolver
import com.prof18.feedflow.shared.presentation.ChangeFeedCategoryViewModel
import com.prof18.feedflow.shared.presentation.HomeViewModel
import com.prof18.feedflow.shared.presentation.model.ArticleListSource
import com.prof18.feedflow.shared.presentation.model.ArticleRevealRequest
import com.prof18.feedflow.shared.presentation.model.HomeDisplayState
import com.prof18.feedflow.shared.presentation.model.NextFeedDisplayState
import com.prof18.feedflow.shared.presentation.model.NextFeedPreviewState
import com.prof18.feedflow.shared.presentation.model.NextFeedPreviewState.NextFeedPreviewDisabledState
import com.prof18.feedflow.shared.presentation.model.NextFeedPreviewState.NextFeedPreviewEnabledState
import com.prof18.feedflow.shared.presentation.model.UIErrorState
import com.prof18.feedflow.shared.presentation.model.databaseErrorMessage
import com.prof18.feedflow.shared.presentation.model.syncErrorMessage
import kotlinx.collections.immutable.toImmutableSet
import org.koin.compose.koinInject

@Composable
internal fun HomeScreen(
    homeViewModel: HomeViewModel,
    navigateToReaderMode: (FeedItemUrlInfo) -> Unit,
    onSettingsButtonClicked: () -> Unit,
    onAddFeedClick: () -> Unit,
    onSearchClick: () -> Unit,
    onAccountsClick: () -> Unit,
    onEditFeedClick: (FeedSource) -> Unit,
    onFeedSuggestionsClick: () -> Unit,
    onNavigateToNextFeed: () -> Unit,
    onImportExportClick: () -> Unit = {},
    articleReveal: ArticleRevealRequest? = null,
    onArticleRevealed: (ArticleRevealRequest) -> Unit = {},
) {
    val browserManager = koinInject<BrowserManager>()
    val changeFeedCategoryViewModel: ChangeFeedCategoryViewModel = koinInject()
    var isDockedDrawerVisible by rememberSaveable {
        mutableStateOf(homeViewModel.getLargeScreenSidebarVisible() ?: true)
    }

    val loadingState by homeViewModel.loadingState.collectAsStateWithLifecycle()
    val feedListState by homeViewModel.feedListState.collectAsStateWithLifecycle()
    val currentFeedFilter = feedListState.feedFilter
    val navDrawerState by homeViewModel.navDrawerState.collectAsStateWithLifecycle()
    val expandedCategoryIds by homeViewModel.expandedDrawerCategoryIds.collectAsStateWithLifecycle()
    val nextFeedPreviewState: NextFeedPreviewState by homeViewModel.nextFeedPreviewState.collectAsStateWithLifecycle()
    val unreadCount by homeViewModel.unreadCountFlow.collectAsStateWithLifecycle(initialValue = null)
    val isUnreadCountHidden by homeViewModel.isUnreadCountHidden.collectAsStateWithLifecycle()
    val feedFontSizes by homeViewModel.feedFontSizeState.collectAsStateWithLifecycle()
    val swipeActions by homeViewModel.swipeActions.collectAsStateWithLifecycle()
    val feedOperation by homeViewModel.feedOperationState.collectAsStateWithLifecycle()
    val feedLayout by homeViewModel.feedLayout.collectAsStateWithLifecycle()
    val isGridLayoutEnabled by homeViewModel.isGridLayoutEnabled.collectAsStateWithLifecycle()
    val isSyncUploadRequired by homeViewModel.isSyncUploadRequired.collectAsStateWithLifecycle()
    val feedItemDisplaySettings by homeViewModel.feedItemDisplaySettings.collectAsStateWithLifecycle()
    val viewMenuState by homeViewModel.viewMenuState.collectAsStateWithLifecycle()
    val pendingNewArticlesCount by homeViewModel.pendingNewArticlesState.collectAsStateWithLifecycle()

    val categoriesState by changeFeedCategoryViewModel.categoriesState.collectAsStateWithLifecycle()

    var showChangeCategorySheet by rememberSaveable { mutableStateOf(false) }
    var showNoFeedsBottomSheet by rememberSaveable { mutableStateOf(false) }
    val changeCategorySheetState = rememberModalBottomSheetState()

    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val strings = LocalFeedFlowStrings.current

    val updateBookmarkStatus = rememberConfirmedBookmarkAction(
        scopeKey = currentFeedFilter,
        onBookmarkClick = homeViewModel::updateBookmarkStatus,
    )
    if (feedOperation != FeedOperation.None) {
        LoadingOperationDialog(feedOperation)
    }

    LaunchedEffect(Unit) {
        changeFeedCategoryViewModel.categoryChangedState.collect {
            showChangeCategorySheet = false
        }
    }

    LaunchedEffect(Unit) {
        homeViewModel.errorState.collect { errorState ->
            when (errorState) {
                is UIErrorState.DatabaseError -> {
                    snackbarHostState.showSnackbar(
                        strings.databaseErrorMessage(errorState.errorCode),
                        duration = SnackbarDuration.Long,
                    )
                }

                is UIErrorState.SyncError -> {
                    val result = snackbarHostState.showSnackbar(
                        message = strings.syncErrorMessage(errorState.errorCode),
                        actionLabel = strings.retryButton.takeIf { errorState.canRetry },
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        homeViewModel.refreshCurrentFilter()
                    }
                }

                is UIErrorState.DeleteFeedSourceError -> {
                    snackbarHostState.showSnackbar(
                        strings.deleteFeedSourceError,
                        duration = SnackbarDuration.Long,
                    )
                }

                is UIErrorState.Offline -> {
                    val result = snackbarHostState.showSnackbar(
                        message = strings.offlineRefreshMessage,
                        actionLabel = strings.retryButton,
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        homeViewModel.refreshCurrentFilter()
                    }
                }
            }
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
        isSyncUploadRequired,
        nextFeedPreviewState,
        strings,
        feedItemDisplaySettings,
        pendingNewArticlesCount,
    ) {
        HomeDisplayState(
            feedItems = feedListState.items,
            navDrawerState = navDrawerState,
            unReadCount = unreadCount?.countFor(feedListState),
            isUnreadCountHidden = isUnreadCountHidden,
            feedUpdateStatus = loadingState,
            feedFontSizes = feedFontSizes,
            currentFeedFilter = currentFeedFilter,
            swipeActions = swipeActions,
            feedLayout = feedLayout,
            isGridLayoutEnabled = isGridLayoutEnabled,
            isSyncUploadRequired = isSyncUploadRequired,
            nextFeedDisplayState = nextFeedPreviewState.asDisplayState(strings.noCategory),
            feedItemDisplaySettings = feedItemDisplaySettings,
            pendingNewArticlesCount = pendingNewArticlesCount,
            isSwitchingFeed = feedListState.isSwitchingFeed,
            switchId = feedListState.switchId,
        )
    }

    val feedListActions = remember(
        homeViewModel,
        updateBookmarkStatus,
        navigateToReaderMode,
        browserManager,
        context,
    ) {
        FeedListActions(
            onClearOldArticlesClicked = homeViewModel::deleteOldFeedItems,
            onDeleteDatabaseClick = { homeViewModel.deleteAllFeeds() },
            refreshData = { homeViewModel.refreshCurrentFilter() },
            requestNewData = { homeViewModel.requestNewFeedsPage() },
            markAllRead = homeViewModel::markAllRead,
            onBackToTimelineClick = { homeViewModel.onFeedFilterSelected(FeedFilter.Timeline) },
            onVisibleFeedItemsChanged = homeViewModel::onVisibleFeedItemsChanged,
            markAsRead = { feedItemId -> homeViewModel.markAsRead(feedItemId.id) },
            openUrl = { urlInfo ->
                openUrl(
                    urlInfo = urlInfo,
                    navigateToReaderMode = navigateToReaderMode,
                    browserManager = browserManager,
                    context = context,
                )
            },
            openInBrowser = { urlInfo ->
                val mode = BrowserResolver.browserActionMode(
                    feedMode = urlInfo.articleOpenMode,
                    globalMode = browserManager.getArticleOpenMode(),
                )
                if (mode == ArticleOpenMode.INTERNAL_BROWSER) {
                    browserManager.openWithInAppBrowser(urlInfo.url, context)
                } else {
                    browserManager.openArticleInBrowser(urlInfo.url, context, preferAppHandler = false)
                }
            },
            updateBookmarkStatus = updateBookmarkStatus,
            updateReadStatus = { feedItemId, isRead -> homeViewModel.updateReadStatus(feedItemId, isRead) },
            markAllAboveAsRead = { feedItemId -> homeViewModel.markAllAboveAsRead(feedItemId) },
            markAllBelowAsRead = { feedItemId -> homeViewModel.markAllBelowAsRead(feedItemId) },
            onShowNewArticlesClick = homeViewModel::onShowNewArticlesClicked,
            onScrolledAwayFromTopChanged = homeViewModel::onFeedListScrolledAwayFromTopChanged,
        )
    }

    val feedManagementActions = remember(
        homeViewModel,
        changeFeedCategoryViewModel,
        onAddFeedClick,
        onEditFeedClick,
        browserManager,
        context,
    ) {
        FeedManagementActions(
            onAddFeedClick = onAddFeedClick,
            onFeedFilterSelected = { feedFilter -> homeViewModel.onFeedFilterSelected(feedFilter) },
            onEditFeedClick = onEditFeedClick,
            onDeleteFeedSourceClick = { feedSource -> homeViewModel.deleteFeedSource(feedSource) },
            onPinFeedClick = { feedSource -> homeViewModel.toggleFeedPin(feedSource) },
            onEditCategoryClick = { categoryId, newName -> homeViewModel.updateCategoryName(categoryId, newName) },
            validateCategoryName = homeViewModel::validateCategoryName,
            onDeleteCategoryClick = { categoryId -> homeViewModel.deleteCategory(categoryId) },
            onChangeFeedCategoryClick = { feedSource ->
                changeFeedCategoryViewModel.loadFeedSource(feedSource)
                showChangeCategorySheet = true
            },
            onOpenWebsite = { url -> browserManager.openUrlWithFavoriteBrowser(url, context) },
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
            onToggleCategory = homeViewModel::toggleDrawerCategory,
        )
    }

    val shareBehavior = remember(context, strings) {
        ShareBehavior(
            onShareClick = { titleAndUrl ->
                context.openShareSheet(
                    title = titleAndUrl.title,
                    url = titleAndUrl.url,
                )
            },
            shareLinkTitle = strings.menuShare,
            shareCommentsTitle = strings.menuShareComments,
        )
    }

    val useDockedDrawer = currentWindowAdaptiveInfo()
        .windowSizeClass
        .isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND)

    AdaptiveHomeView(
        snackbarHostState = snackbarHostState,
        onSettingsButtonClicked = onSettingsButtonClicked,
        onSearchClick = onSearchClick,
        displayState = homeDisplayState,
        expandedCategoryIds = remember(expandedCategoryIds) { expandedCategoryIds.toImmutableSet() },
        feedListActions = feedListActions,
        feedManagementActions = feedManagementActions,
        useDockedDrawer = useDockedDrawer,
        isDockedDrawerVisible = isDockedDrawerVisible,
        onDockedDrawerVisibilityChange = { visible ->
            homeViewModel.setLargeScreenSidebarVisible(visible)
            isDockedDrawerVisible = visible
        },
        shareBehavior = shareBehavior,
        onBackupClick = homeViewModel::enqueueBackup,
        onFeedSuggestionsClick = onFeedSuggestionsClick,
        onImportExportClick = onImportExportClick,
        onOtherWaysToStartClick = {
            showNoFeedsBottomSheet = true
        },
        onNavigateToNextFeed = onNavigateToNextFeed,
        viewMenuState = viewMenuState,
        onFeedOrderChange = homeViewModel::updateFeedOrder,
        onShowReadArticlesTimelineChange = homeViewModel::updateShowReadArticlesTimeline,
        revealArticleId = articleReveal?.takeIf { it.source == ArticleListSource.TIMELINE }?.articleId,
        onArticleRevealed = { articleReveal?.let(onArticleRevealed) },
    )

    if (showChangeCategorySheet) {
        EditCategorySheet(
            sheetState = changeCategorySheetState,
            categoryState = categoriesState,
            onCategorySelected = { categoryId ->
                changeFeedCategoryViewModel.onCategorySelected(categoryId)
            },
            onAddCategory = { categoryName ->
                changeFeedCategoryViewModel.addNewCategory(categoryName)
            },
            onDeleteCategory = { categoryId ->
                changeFeedCategoryViewModel.deleteCategory(categoryId.value)
            },
            onEditCategory = { categoryId, newName ->
                changeFeedCategoryViewModel.editCategory(categoryId, newName)
            },
            validateCategoryName = changeFeedCategoryViewModel::validateCategoryName,
            onDismiss = {
                changeFeedCategoryViewModel.saveCategory()
            },
        )
    }

    if (showNoFeedsBottomSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        NoFeedsBottomSheet(
            sheetState = sheetState,
            onDismissRequest = {
                showNoFeedsBottomSheet = false
            },
            onImportExportClick = {
                showNoFeedsBottomSheet = false
                onImportExportClick()
            },
            onAccountsClick = {
                showNoFeedsBottomSheet = false
                onAccountsClick()
            },
            onFeedSuggestionsClick = {
                showNoFeedsBottomSheet = false
                onFeedSuggestionsClick()
            },
        )
    }
}

private fun openUrl(
    urlInfo: FeedItemUrlInfo,
    navigateToReaderMode: (FeedItemUrlInfo) -> Unit,
    browserManager: BrowserManager,
    context: Context,
) {
    val openMode = urlInfo.resolveArticleOpenMode(browserManager.getArticleOpenMode())
    when {
        // Comments are links, not the article.
        urlInfo.openOnlyOnBrowser -> browserManager.openUrlWithFavoriteBrowser(urlInfo.url, context)
        openMode.isReaderMode() -> navigateToReaderMode(urlInfo)
        openMode == ArticleOpenMode.INTERNAL_BROWSER -> browserManager.openWithInAppBrowser(urlInfo.url, context)
        else -> browserManager.openArticleInBrowser(urlInfo.url, context)
    }
}

fun NextFeedPreviewState.asDisplayState(noCategory: String): NextFeedDisplayState = when (this) {
    is NextFeedPreviewDisabledState -> NextFeedDisplayState.NextFeedDisplayDisabledState
    is NextFeedPreviewEnabledState -> NextFeedDisplayState.NextFeedDisplayEnabledState(this.title ?: noCategory)
}

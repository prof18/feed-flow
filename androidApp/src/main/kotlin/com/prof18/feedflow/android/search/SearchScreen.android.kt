package com.prof18.feedflow.android.search

import androidx.activity.compose.BackHandler
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prof18.feedflow.android.BrowserManager
import com.prof18.feedflow.android.components.rememberConfirmedBookmarkAction
import com.prof18.feedflow.android.openShareSheet
import com.prof18.feedflow.android.ui.preview.PreviewPhone
import com.prof18.feedflow.android.ui.search.SearchScreenContent
import com.prof18.feedflow.android.ui.theme.FeedFlowTheme
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings
import com.prof18.feedflow.core.model.ArticleOpenMode
import com.prof18.feedflow.core.model.FeedFontSizes
import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.model.FeedItemUrlInfo
import com.prof18.feedflow.core.model.SearchFilter
import com.prof18.feedflow.core.model.SearchState
import com.prof18.feedflow.core.model.SwipeActionType
import com.prof18.feedflow.core.model.SwipeActions
import com.prof18.feedflow.core.model.isReaderMode
import com.prof18.feedflow.core.model.resolveArticleOpenMode
import com.prof18.feedflow.core.utils.BrowserResolver
import com.prof18.feedflow.shared.presentation.SearchViewModel
import com.prof18.feedflow.shared.presentation.model.ArticleListSource
import com.prof18.feedflow.shared.presentation.model.ArticleRevealRequest
import com.prof18.feedflow.shared.presentation.model.SearchRequestState
import com.prof18.feedflow.shared.presentation.model.UIErrorState
import com.prof18.feedflow.shared.presentation.model.databaseErrorMessage
import com.prof18.feedflow.shared.presentation.model.syncErrorMessage
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

@Composable
internal fun SearchScreen(
    navigateBack: () -> Unit,
    navigateToReaderMode: (FeedItemUrlInfo) -> Unit,
    navigateToEditFeed: (com.prof18.feedflow.core.model.FeedSource) -> Unit,
    articleReveal: ArticleRevealRequest? = null,
    onArticleRevealed: (ArticleRevealRequest) -> Unit = {},
) {
    val viewModel = koinViewModel<SearchViewModel>()
    val browserManager = koinInject<BrowserManager>()
    val state: SearchState by viewModel.searchState.collectAsStateWithLifecycle()
    val feedFontSizes by viewModel.feedFontSizeState.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQueryState.collectAsStateWithLifecycle()
    val searchFilter by viewModel.searchFilterState.collectAsStateWithLifecycle()
    val currentFeedFilter by viewModel.searchFeedFilterState.collectAsStateWithLifecycle()
    val feedItemDisplaySettings by viewModel.feedItemDisplaySettings.collectAsStateWithLifecycle()
    val searchRequestState by viewModel.searchRequestState.collectAsStateWithLifecycle()
    val swipeActions by viewModel.swipeActions.collectAsStateWithLifecycle()

    val context = LocalContext.current

    val strings = LocalFeedFlowStrings.current
    val onBookmarkClick = rememberConfirmedBookmarkAction(
        scopeKey = currentFeedFilter to searchFilter,
        onBookmarkClick = viewModel::onBookmarkClick,
    )

    val snackbarHostState = remember { SnackbarHostState() }
    val resetAndNavigateBack = {
        viewModel.resetSearch()
        navigateBack()
    }

    BackHandler(onBack = resetAndNavigateBack)

    LaunchedEffect(Unit) {
        viewModel.errorState.collect { errorState ->
            when (errorState) {
                is UIErrorState.DatabaseError -> {
                    snackbarHostState.showSnackbar(
                        strings.databaseErrorMessage(errorState.errorCode),
                        duration = SnackbarDuration.Long,
                    )
                }

                is UIErrorState.SyncError -> {
                    snackbarHostState.showSnackbar(
                        strings.syncErrorMessage(errorState.errorCode),
                        duration = SnackbarDuration.Long,
                    )
                }

                is UIErrorState.DeleteFeedSourceError -> {
                    snackbarHostState.showSnackbar(
                        strings.deleteFeedSourceError,
                        duration = SnackbarDuration.Long,
                    )
                }

                is UIErrorState.Offline -> {
                    snackbarHostState.showSnackbar(
                        strings.offlineRefreshMessage,
                        duration = SnackbarDuration.Long,
                    )
                }
            }
        }
    }

    SearchScreenContent(
        searchState = state,
        searchQuery = searchQuery,
        searchFilter = searchFilter,
        currentFeedFilter = currentFeedFilter,
        feedFontSizes = feedFontSizes,
        shareMenuLabel = strings.menuShare,
        shareCommentsMenuLabel = strings.menuShareComments,
        updateSearchQuery = { query ->
            viewModel.updateSearchQuery(query)
        },
        onSearchFilterSelected = { filter ->
            viewModel.updateSearchFilter(filter)
        },
        navigateBack = resetAndNavigateBack,
        onFeedItemClick = { urlInfo ->
            openSearchResult(
                urlInfo = urlInfo,
                navigateToReaderMode = navigateToReaderMode,
                browserManager = browserManager,
                context = context,
            )
            viewModel.onReadStatusClick(FeedItemId(urlInfo.id), true)
        },
        onBookmarkClick = onBookmarkClick,
        onReadStatusClick = { feedItemId, isRead ->
            viewModel.onReadStatusClick(feedItemId, isRead)
        },
        onMarkAllAboveAsRead = { feedItemId ->
            viewModel.markAllAboveAsRead(feedItemId)
        },
        onMarkAllBelowAsRead = { feedItemId ->
            viewModel.markAllBelowAsRead(feedItemId)
        },
        onCommentClick = { urlInfo ->
            browserManager.openUrlWithFavoriteBrowser(urlInfo.url, context)
            viewModel.onReadStatusClick(FeedItemId(urlInfo.id), true)
        },
        snackbarHost = {
            SnackbarHost(snackbarHostState)
        },
        onShareClick = { titleAndUrl ->
            context.openShareSheet(
                title = titleAndUrl.title,
                url = titleAndUrl.url,
            )
        },
        onOpenFeedSettings = navigateToEditFeed,
        onOpenFeedWebsite = { url ->
            browserManager.openUrlWithFavoriteBrowser(url, context)
        },
        swipeActions = swipeActions,
        onOpenInBrowser = { urlInfo ->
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
        feedItemDisplaySettings = feedItemDisplaySettings,
        isSearchInFlight = searchRequestState is SearchRequestState.Loading,
        revealArticleId = articleReveal?.takeIf { it.source == ArticleListSource.SEARCH }?.articleId,
        onArticleRevealed = { articleReveal?.let(onArticleRevealed) },
    )
}

private fun openSearchResult(
    urlInfo: FeedItemUrlInfo,
    navigateToReaderMode: (FeedItemUrlInfo) -> Unit,
    browserManager: BrowserManager,
    context: android.content.Context,
) {
    val openMode = urlInfo.resolveArticleOpenMode(browserManager.getArticleOpenMode())
    when {
        openMode.isReaderMode() -> navigateToReaderMode(urlInfo)
        openMode == ArticleOpenMode.INTERNAL_BROWSER -> browserManager.openWithInAppBrowser(urlInfo.url, context)
        else -> browserManager.openArticleInBrowser(urlInfo.url, context)
    }
}

@PreviewPhone
@Composable
private fun Preview() {
    FeedFlowTheme {
        SearchScreenContent(
            searchState = SearchState.EmptyState,
            feedFontSizes = FeedFontSizes(),
            shareCommentsMenuLabel = "Share Comments",
            shareMenuLabel = "Share",
            searchQuery = "",
            searchFilter = SearchFilter.All,
            currentFeedFilter = null,
            updateSearchQuery = {},
            onSearchFilterSelected = {},
            navigateBack = {},
            onFeedItemClick = {},
            onBookmarkClick = { _, _ -> },
            onReadStatusClick = { _, _ -> },
            onMarkAllAboveAsRead = { _ -> },
            onMarkAllBelowAsRead = { _ -> },
            onCommentClick = {},
            onShareClick = { _ -> },
            onOpenFeedSettings = {},
            onOpenFeedWebsite = {},
            swipeActions = SwipeActions(
                leftSwipeAction = SwipeActionType.NONE,
                rightSwipeAction = SwipeActionType.NONE,
            ),
            onOpenInBrowser = {},
        )
    }
}

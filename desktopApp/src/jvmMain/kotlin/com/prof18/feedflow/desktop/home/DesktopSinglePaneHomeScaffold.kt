package com.prof18.feedflow.desktop.home

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.prof18.feedflow.desktop.ui.DesktopFeedbackState
import com.prof18.feedflow.desktop.ui.FeedListActions
import com.prof18.feedflow.desktop.ui.FeedManagementActions
import com.prof18.feedflow.desktop.ui.ShareBehavior
import com.prof18.feedflow.shared.presentation.model.HomeDisplayState

@Composable
internal fun DesktopSinglePaneHomeScaffold(
    displayState: HomeDisplayState,
    feedListActions: FeedListActions,
    feedManagementActions: FeedManagementActions,
    shareBehavior: ShareBehavior,
    listState: LazyListState,
    gridState: LazyStaggeredGridState,
    snackbarHostState: DesktopFeedbackState,
    onSearchClick: () -> Unit,
    pendingNewArticlesCount: Int,
    onShowNewArticlesClicked: () -> Unit,
    onAccountsClick: () -> Unit,
    onImportFeedsClick: () -> Unit = {},
    revealArticleId: String? = null,
    onArticleRevealed: () -> Unit = {},
    listFocusArticleId: String? = null,
    onListFocusArticleIdChange: (String?) -> Unit = {},
) {
    DesktopHomeWorkspace(
        displayState = displayState,
        feedListActions = feedListActions,
        feedManagementActions = feedManagementActions,
        shareBehavior = shareBehavior,
        listState = listState,
        gridState = gridState,
        snackbarHostState = snackbarHostState,
        onSearchClick = onSearchClick,
        pendingNewArticlesCount = pendingNewArticlesCount,
        onShowNewArticlesClicked = onShowNewArticlesClicked,
        onAccountsClick = onAccountsClick,
        onImportFeedsClick = onImportFeedsClick,
        multiPane = false,
        revealArticleId = revealArticleId,
        onArticleRevealed = onArticleRevealed,
        listFocusArticleId = listFocusArticleId,
        onListFocusArticleIdChange = onListFocusArticleIdChange,
    )
}

internal fun usesDockedDrawerForWidth(width: Dp): Boolean = width >= 600.dp

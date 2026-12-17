package com.prof18.feedflow.android.feedsourcelist

import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.PopupProperties
import com.prof18.feedflow.android.feedverification.WebsiteVerificationExplanationDialog
import com.prof18.feedflow.android.ui.components.DeleteFeedSourceDialog
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.shared.presentation.FeedSourceListViewModel
import org.koin.compose.viewmodel.koinViewModel

@Composable
internal fun FeedSourceContextMenu(
    showFeedMenu: Boolean,
    feedSource: FeedSource,
    hideMenu: () -> Unit,
    onEditFeedClick: (FeedSource) -> Unit,
    onDeleteFeedSourceClick: (FeedSource) -> Unit,
    onPinFeedClick: (FeedSource) -> Unit,
    onChangeFeedCategoryClick: (FeedSource) -> Unit,
    onRenameFeedSourceClick: ((FeedSource) -> Unit)? = null,
    onOpenWebsite: ((String) -> Unit),
) {
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showVerificationExplanation by remember(feedSource.url) { mutableStateOf(false) }
    val viewModel = koinViewModel<FeedSourceListViewModel>()

    DropdownMenu(
        expanded = showFeedMenu,
        onDismissRequest = hideMenu,
        shape = MaterialTheme.shapes.large,
        properties = PopupProperties(
            focusable = true,
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
        ),
    ) {
        if (showFeedMenu) {
            FeedSourceVerificationActions(feedSource, hideMenu) { showVerificationExplanation = true }
        }
        FeedSourceMenuItems(
            feedSource = feedSource,
            hideMenu = hideMenu,
            onOpenWebsite = onOpenWebsite,
            onEditFeed = { onEditFeedClick(feedSource) },
            onChangeCategory = { onChangeFeedCategoryClick(feedSource) },
            onTogglePin = { onPinFeedClick(feedSource) },
            onDelete = { showDeleteDialog = true },
            onRename = onRenameFeedSourceClick?.let { onRename -> { onRename(feedSource) } },
        )
    }

    if (showVerificationExplanation) {
        WebsiteVerificationExplanationDialog(
            websiteUrl = feedSource.url,
            onDismiss = { showVerificationExplanation = false },
            onConfirm = {
                showVerificationExplanation = false
                viewModel.verifyWebsite(feedSource)
            },
            feedTitles = listOf(feedSource.title),
        )
    }
    if (showDeleteDialog) {
        DeleteFeedSourceDialog(
            feedName = feedSource.title,
            onConfirm = {
                onDeleteFeedSourceClick(feedSource)
                showDeleteDialog = false
            },
            onDismiss = { showDeleteDialog = false },
        )
    }
}

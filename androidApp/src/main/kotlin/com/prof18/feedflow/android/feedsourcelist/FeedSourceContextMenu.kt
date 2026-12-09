package com.prof18.feedflow.android.feedsourcelist

import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.PopupProperties
import com.prof18.feedflow.android.feedverification.WebsiteVerificationExplanationDialog
import com.prof18.feedflow.android.ui.components.DeleteFeedSourceDialog
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings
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
    onChangeFeedCategoryClick: ((FeedSource) -> Unit)? = null,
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
        // 1. Delete (least frequent + destructive - keep far from accidental taps)
        DropdownMenuItem(
            text = {
                Text(LocalFeedFlowStrings.current.deleteFeed)
            },
            onClick = {
                hideMenu()
                showDeleteDialog = true
            },
        )

        // 2. Open website (rare - only for checking if feed/website is still alive)
        val websiteUrl = feedSource.websiteUrlFallback()
        if (websiteUrl != null) {
            DropdownMenuItem(
                text = {
                    Text(LocalFeedFlowStrings.current.openWebsiteButton)
                },
                onClick = {
                    onOpenWebsite(websiteUrl)
                    hideMenu()
                },
            )
        }

        // 3. Rename feed (if available)
        if (onRenameFeedSourceClick != null) {
            DropdownMenuItem(
                text = {
                    Text(LocalFeedFlowStrings.current.renameFeedSourceNameButton)
                },
                onClick = {
                    onRenameFeedSourceClick(feedSource)
                    hideMenu()
                },
            )
        }

        // 4. Feed settings (medium frequency - occasional settings adjustment)
        DropdownMenuItem(
            text = {
                Text(LocalFeedFlowStrings.current.openFeedSettings)
            },
            onClick = {
                onEditFeedClick(feedSource)
                hideMenu()
            },
        )

        // 5. Change category (frequent - organizing feeds)
        if (onChangeFeedCategoryClick != null) {
            DropdownMenuItem(
                text = {
                    Text(LocalFeedFlowStrings.current.changeCategory)
                },
                onClick = {
                    onChangeFeedCategoryClick(feedSource)
                    hideMenu()
                },
            )
        }

        // 6. Pin (most frequent - at bottom for easy thumb reach)
        DropdownMenuItem(
            text = {
                Text(
                    if (feedSource.isPinned) {
                        LocalFeedFlowStrings.current.menuRemoveFromPinned
                    } else {
                        LocalFeedFlowStrings.current.menuAddToPinned
                    },
                )
            },
            onClick = {
                onPinFeedClick(feedSource)
                hideMenu()
            },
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

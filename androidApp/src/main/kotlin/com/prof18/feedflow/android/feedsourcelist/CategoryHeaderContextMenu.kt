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
import com.prof18.feedflow.android.ui.components.ConfirmationDialog
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings
import com.prof18.feedflow.core.model.FeedSource
import kotlinx.collections.immutable.ImmutableList

@Composable
internal fun CategoryHeaderContextMenu(
    showMenu: Boolean,
    feedSources: ImmutableList<FeedSource>,
    categoryName: String,
    hideMenu: () -> Unit,
    onDeleteAllFeedsClick: (ImmutableList<FeedSource>) -> Unit,
) {
    var showConfirmation by remember { mutableStateOf(false) }

    DropdownMenu(
        expanded = showMenu,
        onDismissRequest = hideMenu,
        shape = MaterialTheme.shapes.large,
        properties = PopupProperties(
            focusable = true,
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
        ),
    ) {
        DropdownMenuItem(
            text = {
                Text(LocalFeedFlowStrings.current.deleteAllFeedsInCategory)
            },
            onClick = {
                hideMenu()
                showConfirmation = true
            },
        )
    }

    if (showConfirmation) {
        ConfirmationDialog(
            title = LocalFeedFlowStrings.current.deleteAllFeedsInNamedCategoryTitle(categoryName),
            message = LocalFeedFlowStrings.current.deleteAllFeedsConfirmationMessage,
            onConfirm = {
                onDeleteAllFeedsClick(feedSources)
            },
            onDismiss = {
                showConfirmation = false
            },
            confirmButtonText = LocalFeedFlowStrings.current.deleteFeed,
            isDestructive = true,
        )
    }
}

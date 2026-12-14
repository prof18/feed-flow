package com.prof18.feedflow.android.feedsourcelist

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.prof18.feedflow.android.ui.style.Spacing
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings
import com.prof18.feedflow.core.model.FeedSource

@Composable
internal fun ColumnScope.FeedSourceMenuItems(
    feedSource: FeedSource,
    hideMenu: () -> Unit,
    onOpenWebsite: (String) -> Unit,
    onEditFeed: () -> Unit,
    onChangeCategory: () -> Unit,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit,
    onMarkAllRead: (() -> Unit)? = null,
    onRename: (() -> Unit)? = null,
) {
    val strings = LocalFeedFlowStrings.current

    if (onMarkAllRead != null) {
        FeedSourceMenuItem(strings.markAllReadButton, Icons.Default.DoneAll) {
            hideMenu()
            onMarkAllRead()
        }
    }

    val websiteUrl = feedSource.websiteUrlFallback()
    if (websiteUrl != null) {
        FeedSourceMenuItem(strings.openWebsiteButton, Icons.Default.Public) {
            hideMenu()
            onOpenWebsite(websiteUrl)
        }
    }

    FeedSourceMenuItem(strings.openFeedSettings, Icons.Default.Settings) {
        hideMenu()
        onEditFeed()
    }

    if (onRename != null) {
        FeedSourceMenuItem(strings.renameFeedSourceNameButton, Icons.Default.DriveFileRenameOutline) {
            hideMenu()
            onRename()
        }
    }

    FeedSourceMenuItem(strings.changeCategory, Icons.Default.Folder) {
        hideMenu()
        onChangeCategory()
    }

    FeedSourceMenuItem(
        text = if (feedSource.isPinned) strings.menuRemoveFromPinned else strings.menuAddToPinned,
        icon = if (feedSource.isPinned) Icons.Outlined.PushPin else Icons.Default.PushPin,
    ) {
        hideMenu()
        onTogglePin()
    }

    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = Spacing.xsmall),
        thickness = 0.2.dp,
        color = Color.Gray,
    )

    val errorColor = MaterialTheme.colorScheme.error
    DropdownMenuItem(
        text = { Text(strings.deleteFeed) },
        leadingIcon = { Icon(imageVector = Icons.Default.Delete, contentDescription = null) },
        colors = MenuDefaults.itemColors(textColor = errorColor, leadingIconColor = errorColor),
        onClick = {
            hideMenu()
            onDelete()
        },
    )
}

@Composable
private fun FeedSourceMenuItem(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(text) },
        leadingIcon = { Icon(imageVector = icon, contentDescription = null) },
        onClick = onClick,
    )
}

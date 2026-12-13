package com.prof18.feedflow.android.home.drawer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import com.prof18.feedflow.android.feedsourcelist.FeedSourceMenuItems
import com.prof18.feedflow.android.ui.components.ConfirmationDialog
import com.prof18.feedflow.android.ui.components.DeleteFeedSourceDialog
import com.prof18.feedflow.android.ui.feedsourcelist.singleAndLongClickModifier
import com.prof18.feedflow.android.ui.style.Spacing
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.shared.presentation.model.markAllReadConfirmationTitle

@Composable
internal fun AndroidFeedSourceDrawerItem(
    feedSource: FeedSource,
    label: @Composable () -> Unit,
    selected: Boolean,
    drawerItemVisualStyle: DrawerItemVisualStyle,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
    onEditFeedClick: (FeedSource) -> Unit,
    onDeleteFeedSourceClick: (FeedSource) -> Unit,
    onPinFeedClick: (FeedSource) -> Unit,
    onChangeFeedCategoryClick: (FeedSource) -> Unit,
    onOpenWebsite: (String) -> Unit,
    onMarkAllReadForFeedSourceClick: (FeedSource) -> Unit,
    unreadCount: Long,
    modifier: Modifier = Modifier,
    dragHandle: (@Composable () -> Unit)? = null,
) {
    var showFeedMenu by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showMarkAllReadDialog by remember(feedSource.id) { mutableStateOf(false) }
    val itemShape = drawerItemVisualStyle.itemShape
    val itemColors = drawerItemColors(drawerItemVisualStyle)

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (feedSource.fetchFailed) {
            TooltipBox(
                modifier = Modifier
                    .padding(start = Spacing.regular),
                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                tooltip = {
                    PlainTooltip {
                        Text(LocalFeedFlowStrings.current.feedFetchFailedTooltip)
                    }
                },
                state = rememberTooltipState(),
            ) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = Color(color = 0xFFFF8F00),
                )
            }
            Spacer(Modifier.width(Spacing.small))
        }

        Surface(
            selected = selected,
            onClick = onClick,
            modifier = Modifier
                .semantics { role = Role.Tab }
                .heightIn(min = drawerItemVisualStyle.itemMinHeight)
                .fillMaxWidth(),
            shape = itemShape,
            color = itemColors.containerColor(selected).value,
        ) {
            val paddingStart = if (feedSource.fetchFailed) {
                Spacing.xsmall
            } else {
                Spacing.regular
            }
            Row(
                Modifier
                    .singleAndLongClickModifier(
                        onClick = { onClick() },
                        onLongClick = { showFeedMenu = true },
                    )
                    .padding(start = paddingStart, end = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    val iconColor = itemColors.iconColor(selected).value
                    CompositionLocalProvider(LocalContentColor provides iconColor, content = icon)
                    Spacer(Modifier.width(12.dp))

                    Box(Modifier.weight(1f)) {
                        val labelColor = itemColors.textColor(selected).value
                        CompositionLocalProvider(LocalContentColor provides labelColor, content = label)
                    }
                }

                if (unreadCount > 0 && dragHandle == null) {
                    Text(
                        modifier = Modifier.padding(start = Spacing.small),
                        text = unreadCount.toString(),
                        style = MaterialTheme.typography.labelMedium,
                        color = itemColors.textColor(selected).value,
                    )
                }

                dragHandle?.invoke()
            }

            DropdownMenu(
                expanded = showFeedMenu,
                onDismissRequest = { showFeedMenu = false },
                shape = MaterialTheme.shapes.large,
                properties = PopupProperties(
                    focusable = true,
                    dismissOnBackPress = true,
                    dismissOnClickOutside = true,
                ),
            ) {
                FeedSourceMenuItems(
                    feedSource = feedSource,
                    hideMenu = { showFeedMenu = false },
                    onOpenWebsite = onOpenWebsite,
                    onEditFeed = { onEditFeedClick(feedSource) },
                    onChangeCategory = { onChangeFeedCategoryClick(feedSource) },
                    onTogglePin = { onPinFeedClick(feedSource) },
                    onDelete = { showDeleteDialog = true },
                    onMarkAllRead = if (unreadCount > 0) {
                        { showMarkAllReadDialog = true }
                    } else {
                        null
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

            if (showMarkAllReadDialog) {
                val strings = LocalFeedFlowStrings.current
                ConfirmationDialog(
                    title = strings.markAllReadConfirmationTitle(FeedFilter.Source(feedSource)),
                    message = strings.markAllReadConfirmationMessage,
                    onConfirm = { onMarkAllReadForFeedSourceClick(feedSource) },
                    onDismiss = { showMarkAllReadDialog = false },
                    confirmButtonText = strings.menuMarkAsRead,
                )
            }
        }
    }
}

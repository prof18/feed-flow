package com.prof18.feedflow.android.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.prof18.feedflow.android.home.drawer.DrawerE2eIds
import com.prof18.feedflow.android.ui.icons.CloseSidebar
import com.prof18.feedflow.android.ui.icons.CloseSidebarReversed
import com.prof18.feedflow.android.ui.icons.OpenSidebar
import com.prof18.feedflow.android.ui.icons.OpenSidebarReversed
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedOrder
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.shared.presentation.model.HomeDisplayState
import com.prof18.feedflow.shared.presentation.model.HomeViewMenuState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeFloatingToolbar(
    displayState: HomeDisplayState,
    showDrawerMenu: Boolean,
    isDrawerOpen: Boolean,
    isDrawerDocked: Boolean,
    onDrawerMenuClick: () -> Unit,
    onMarkAllReadClicked: (FeedFilter) -> Unit,
    onClearOldArticlesClicked: (FeedFilter) -> Unit,
    onRefreshClick: () -> Unit,
    onSearchClick: () -> Unit,
    onEditFeedClick: (FeedSource) -> Unit,
    onBackupClick: () -> Unit,
    viewMenuState: HomeViewMenuState,
    onFeedOrderChange: (FeedOrder) -> Unit,
    onShowReadArticlesTimelineChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showMenu by remember { mutableStateOf(false) }
    var showViewOptionsSheet by remember { mutableStateOf(false) }
    val viewOptionsSheetState = rememberModalBottomSheetState()
    val strings = LocalFeedFlowStrings.current
    val currentFeedFilter = displayState.currentFeedFilter
    val toolbarContainerColor = homeFloatingToolbarContainerColor()
    val toolbarBorder = homeFloatingToolbarBorder()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 16.dp)
            .padding(top = FloatingToolbarDefaults.ScreenOffset),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            modifier = Modifier
                .weight(1f, fill = false),
            shape = FloatingToolbarDefaults.ContainerShape,
            color = toolbarContainerColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = 6.dp,
            border = toolbarBorder,
        ) {
            Row(
                modifier = Modifier.padding(end = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showDrawerMenu) {
                    DrawerIcon(
                        onDrawerMenuClick = onDrawerMenuClick,
                        isDrawerOpen = isDrawerOpen,
                        isDrawerDocked = isDrawerDocked,
                    )

                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(28.dp)
                            .background(
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                            ),
                    )

                    Spacer(modifier = Modifier.width(12.dp))
                } else {
                    Spacer(modifier = Modifier.width(16.dp))
                }

                val showCount = !displayState.isUnreadCountHidden &&
                    currentFeedFilter !is FeedFilter.Read &&
                    currentFeedFilter !is FeedFilter.Bookmarks

                Column(
                    horizontalAlignment = Alignment.Start,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        modifier = Modifier.widthIn(max = 180.dp),
                        text = currentFeedFilter.getTitle(),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    if (showCount) {
                        // Empty until loaded: the line keeps its height, so the title doesn't jump.
                        Text(
                            text = displayState.unReadCount?.toString().orEmpty(),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Surface(
            shape = FloatingToolbarDefaults.ContainerShape,
            color = toolbarContainerColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = 6.dp,
            border = toolbarBorder,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    modifier = Modifier.testTag(HomeToolbarE2eIds.SEARCH_BUTTON),
                    onClick = onSearchClick,
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = strings.searchButtonContentDescription,
                    )
                }

                Box {
                    IconButton(
                        modifier = Modifier.testTag(HomeToolbarE2eIds.MORE_MENU_BUTTON),
                        onClick = { showMenu = !showMenu },
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = strings.moreOptionsButtonContentDescription,
                        )
                    }

                    HomeAppBarDropdownMenu(
                        showMenu = showMenu,
                        feedFilter = currentFeedFilter,
                        closeMenu = { showMenu = false },
                        onRefreshClick = onRefreshClick,
                        onMarkAllReadClicked = onMarkAllReadClicked,
                        onClearOldArticlesClicked = onClearOldArticlesClicked,
                        onEditFeedClick = { feedSource ->
                            showMenu = false
                            onEditFeedClick(feedSource)
                        },
                        isSyncUploadRequired = displayState.isSyncUploadRequired,
                        onBackupClick = {
                            showMenu = false
                            onBackupClick()
                        },
                        onViewOptionsClick = { showViewOptionsSheet = true },
                    )
                }
            }
        }
    }

    if (showViewOptionsSheet) {
        HomeViewOptionsBottomSheet(
            state = viewMenuState,
            onFeedOrderChange = onFeedOrderChange,
            onShowReadArticlesTimelineChange = onShowReadArticlesTimelineChange,
            onDismiss = { showViewOptionsSheet = false },
            sheetState = viewOptionsSheetState,
        )
    }
}

@Composable
@ReadOnlyComposable
internal fun homeFloatingToolbarContainerColor(): Color {
    return if (isSystemInDarkTheme()) {
        MaterialTheme.colorScheme.surfaceContainerHighest
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
}

@Composable
@ReadOnlyComposable
internal fun homeFloatingToolbarBorder(): BorderStroke? {
    return if (isSystemInDarkTheme()) {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    } else {
        null
    }
}

@Composable
@ReadOnlyComposable
private fun FeedFilter.getTitle(): String =
    when (this) {
        is FeedFilter.Category -> this.feedCategory.title
        is FeedFilter.Source -> this.feedSource.title
        FeedFilter.Timeline -> LocalFeedFlowStrings.current.appName
        FeedFilter.Read -> LocalFeedFlowStrings.current.drawerTitleRead
        FeedFilter.Bookmarks -> LocalFeedFlowStrings.current.drawerTitleBookmarks
        FeedFilter.Uncategorized -> LocalFeedFlowStrings.current.noCategory
    }

@Composable
private fun DrawerIcon(onDrawerMenuClick: () -> Unit, isDrawerOpen: Boolean, isDrawerDocked: Boolean) {
    val strings = LocalFeedFlowStrings.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    IconButton(
        modifier = Modifier.testTag(DrawerE2eIds.MENU_BUTTON),
        onClick = onDrawerMenuClick,
    ) {
        val icon = when {
            isDrawerOpen && isRtl -> CloseSidebarReversed
            isDrawerOpen -> CloseSidebar
            isRtl -> OpenSidebarReversed
            else -> OpenSidebar
        }
        Icon(
            imageVector = icon,
            contentDescription = when {
                !isDrawerDocked -> strings.drawerMenuButtonContentDescription
                isDrawerOpen -> strings.menuHideSidebar
                else -> strings.menuShowSidebar
            },
            tint = MaterialTheme.colorScheme.onSurface,
        )
    }
}

package com.prof18.feedflow.android.feedsourcelist

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import com.prof18.feedflow.android.ui.components.ConfirmationDialog
import com.prof18.feedflow.android.ui.components.DeleteCategoryDialog
import com.prof18.feedflow.android.ui.components.EditCategoryNameDialog
import com.prof18.feedflow.android.ui.style.Spacing
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings
import com.prof18.feedflow.core.model.CategoryId
import com.prof18.feedflow.core.model.CategoryName
import com.prof18.feedflow.core.model.CategoryNameValidationResult
import com.prof18.feedflow.core.model.FeedSource
import kotlinx.collections.immutable.ImmutableList

@Composable
internal fun CategoryHeaderContextMenu(
    showMenu: Boolean,
    categoryId: CategoryId?,
    feedSources: ImmutableList<FeedSource>,
    headerText: String,
    hideMenu: () -> Unit,
    categoryActions: FeedSourceListCategoryActions,
) {
    var showDeleteAllFeedsConfirmation by remember { mutableStateOf(false) }
    var showRenameDialog by rememberSaveable { mutableStateOf(false) }
    var showDeleteCategoryDialog by remember { mutableStateOf(false) }
    val strings = LocalFeedFlowStrings.current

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
        if (categoryId != null) {
            DropdownMenuItem(
                modifier = Modifier.testTag(FeedSourceListE2eIds.CATEGORY_MENU_RENAME),
                text = { Text(strings.renameCategory) },
                onClick = {
                    hideMenu()
                    showRenameDialog = true
                },
            )

            DropdownMenuItem(
                modifier = Modifier.testTag(FeedSourceListE2eIds.CATEGORY_MENU_DELETE_CATEGORY),
                text = { Text(strings.deleteCategory) },
                onClick = {
                    hideMenu()
                    showDeleteCategoryDialog = true
                },
            )

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = Spacing.xsmall),
                thickness = 0.2.dp,
                color = Color.Gray,
            )
        }

        DropdownMenuItem(
            modifier = Modifier.testTag(FeedSourceListE2eIds.CATEGORY_MENU_DELETE_ALL_FEEDS),
            text = {
                Text(
                    text = strings.deleteAllFeedsInCategory,
                    color = MaterialTheme.colorScheme.error,
                )
            },
            onClick = {
                hideMenu()
                showDeleteAllFeedsConfirmation = true
            },
        )
    }

    if (showDeleteAllFeedsConfirmation) {
        ConfirmationDialog(
            title = strings.deleteAllFeedsInNamedCategoryTitle(headerText),
            message = strings.deleteAllFeedsConfirmationMessage,
            onConfirm = {
                categoryActions.onDeleteAllFeeds(feedSources)
            },
            onDismiss = {
                showDeleteAllFeedsConfirmation = false
            },
            confirmButtonText = strings.deleteFeed,
            isDestructive = true,
        )
    }

    if (categoryId != null) {
        EditCategoryNameDialog(
            showDialog = showRenameDialog,
            categoryId = categoryId,
            initialCategoryName = headerText,
            onDismiss = { showRenameDialog = false },
            validateCategoryName = categoryActions.validateCategoryName,
            onEditCategory = categoryActions.onRenameCategory,
        )

        if (showDeleteCategoryDialog) {
            DeleteCategoryDialog(
                categoryName = headerText,
                onDismiss = { showDeleteCategoryDialog = false },
                onDeleteCategory = {
                    categoryActions.onDeleteCategory(categoryId)
                    showDeleteCategoryDialog = false
                },
            )
        }
    }
}

data class FeedSourceListCategoryActions(
    val onRenameCategory: (CategoryId, CategoryName) -> Unit = { _, _ -> },
    val validateCategoryName: (CategoryId?, CategoryName) -> CategoryNameValidationResult = { _, _ ->
        CategoryNameValidationResult.VALID
    },
    val onDeleteCategory: (CategoryId) -> Unit = {},
    val onDeleteAllFeeds: (List<FeedSource>) -> Unit = {},
)

package com.prof18.feedflow.desktop.home.drawer

import androidx.compose.runtime.Composable
import com.prof18.feedflow.core.model.CategoryId
import com.prof18.feedflow.core.model.CategoryName
import com.prof18.feedflow.core.model.CategoryNameValidationResult
import com.prof18.feedflow.desktop.feedforms.CategoryNameDialog
import com.prof18.feedflow.desktop.ui.LocalFeedFlowStrings
import com.prof18.feedflow.desktop.ui.components.ConfirmationDialog

@Composable
internal fun DrawerDeleteAllFeedsDialog(
    showDialog: Boolean,
    categoryName: String,
    onDismiss: () -> Unit,
    onDeleteAllFeeds: () -> Unit,
) {
    if (!showDialog) return
    val strings = LocalFeedFlowStrings.current
    ConfirmationDialog(
        title = strings.deleteAllFeedsInNamedCategoryTitle(categoryName),
        message = strings.deleteAllFeedsConfirmationMessage,
        confirmLabel = strings.deleteFeed,
        onConfirm = onDeleteAllFeeds,
        onDismiss = onDismiss,
        destructive = true,
    )
}

@Composable
internal fun DrawerDeleteCategoryDialog(
    showDialog: Boolean,
    categoryId: CategoryId,
    categoryName: String,
    onDismiss: () -> Unit,
    onDeleteCategory: (CategoryId) -> Unit,
) {
    if (!showDialog) return
    val strings = LocalFeedFlowStrings.current
    ConfirmationDialog(
        title = strings.deleteNamedTitle(categoryName),
        message = strings.deleteCategoryConfirmationMessage,
        confirmLabel = strings.deleteFeed,
        onConfirm = { onDeleteCategory(categoryId) },
        onDismiss = onDismiss,
        destructive = true,
    )
}

@Composable
internal fun DrawerEditCategoryNameDialog(
    showDialog: Boolean,
    categoryId: CategoryId,
    initialCategoryName: String,
    onDismiss: () -> Unit,
    validateCategoryName: (CategoryId?, CategoryName) -> CategoryNameValidationResult,
    onEditCategory: (CategoryId, CategoryName) -> Unit,
) {
    CategoryNameDialog(
        visible = showDialog,
        title = LocalFeedFlowStrings.current.editCategory,
        initialName = initialCategoryName,
        categoryId = categoryId,
        validateCategoryName = validateCategoryName,
        onDismiss = onDismiss,
        onSave = { name ->
            onEditCategory(categoryId, name)
            onDismiss()
        },
    )
}

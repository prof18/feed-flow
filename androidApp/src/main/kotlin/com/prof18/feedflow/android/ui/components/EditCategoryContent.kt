package com.prof18.feedflow.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.prof18.feedflow.android.ui.feed.FeedFormE2eIds
import com.prof18.feedflow.android.ui.style.Spacing
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings
import com.prof18.feedflow.core.model.CategoriesState
import com.prof18.feedflow.core.model.CategoryId
import com.prof18.feedflow.core.model.CategoryName
import com.prof18.feedflow.core.model.CategoryNameValidationResult
import kotlinx.collections.immutable.ImmutableList

@Composable
fun CategoryFlowRow(
    categories: ImmutableList<CategoriesState.CategoryItem>,
    onCategorySelected: (CategoryId) -> Unit,
    onEditCategory: (CategoriesState.CategoryItem) -> Unit,
    onDeleteCategory: (CategoriesState.CategoryItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.small),
        verticalArrangement = Arrangement.spacedBy(Spacing.small),
    ) {
        categories.forEach { category ->
            CategoryChip(
                label = category.name ?: LocalFeedFlowStrings.current.noCategorySelectedHeader,
                isSelected = category.isSelected,
                onCategoryClick = { onCategorySelected(CategoryId(category.id)) },
                onEditClick = if (category.name != null) {
                    { onEditCategory(category) }
                } else {
                    null
                },
                onDeleteClick = if (category.name != null) {
                    { onDeleteCategory(category) }
                } else {
                    null
                },
                usePrimaryColor = category.name != null,
            )
        }
    }
}

@Composable
fun EditCategoryDialogs(
    showAddCategoryDialog: Boolean,
    categoryToDelete: CategoriesState.CategoryItem?,
    categoryToEdit: CategoriesState.CategoryItem?,
    onDismissAddDialog: () -> Unit,
    onDismissDeleteDialog: () -> Unit,
    onDismissEditDialog: () -> Unit,
    onAddCategory: (CategoryName) -> Unit,
    onDeleteCategory: (CategoryId) -> Unit,
    onEditCategory: (CategoryId, CategoryName) -> Unit,
    validateCategoryName: (CategoryId?, CategoryName) -> CategoryNameValidationResult,
) {
    AddCategoryDialog(
        showDialog = showAddCategoryDialog,
        onDismiss = onDismissAddDialog,
        validateCategoryName = validateCategoryName,
        onAddCategory = { categoryName ->
            onAddCategory(categoryName)
            onDismissAddDialog()
        },
    )

    if (categoryToDelete != null) {
        DeleteCategoryDialog(
            categoryName = categoryToDelete.name ?: LocalFeedFlowStrings.current.noCategory,
            onDismiss = onDismissDeleteDialog,
            onDeleteCategory = {
                onDeleteCategory(CategoryId(categoryToDelete.id))
                onDismissDeleteDialog()
            },
        )
    }

    EditCategoryNameDialog(
        showDialog = categoryToEdit != null,
        categoryId = CategoryId(categoryToEdit?.id.orEmpty()),
        initialCategoryName = categoryToEdit?.name.orEmpty(),
        onDismiss = onDismissEditDialog,
        validateCategoryName = validateCategoryName,
        onEditCategory = { categoryId, newName ->
            onEditCategory(categoryId, newName)
            onDismissEditDialog()
        },
    )
}

@Composable
fun AddCategoryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TextButton(
        onClick = onClick,
        modifier = modifier
            .testTag(FeedFormE2eIds.CATEGORY_SHEET_ADD)
            .fillMaxWidth(),
    ) {
        Icon(
            imageVector = Icons.Filled.Add,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(Spacing.small))
        Text(
            text = LocalFeedFlowStrings.current.newCategoryButton,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
fun CategoryLoadingOverlay(
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLow),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(48.dp),
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

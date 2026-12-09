package com.prof18.feedflow.android.ui.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings

@Composable
fun DeleteCategoryDialog(
    categoryName: String,
    onDismiss: () -> Unit,
    onDeleteCategory: () -> Unit,
) {
    val strings = LocalFeedFlowStrings.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.deleteNamedTitle(categoryName)) },
        text = { Text(strings.deleteCategoryConfirmationMessage) },
        confirmButton = {
            TextButton(onClick = onDeleteCategory) {
                Text(
                    text = strings.deleteFeed,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.cancelButton)
            }
        },
    )
}

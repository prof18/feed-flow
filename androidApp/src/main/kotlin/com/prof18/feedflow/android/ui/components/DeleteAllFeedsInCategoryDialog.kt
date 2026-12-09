package com.prof18.feedflow.android.ui.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings

@Composable
fun DeleteAllFeedsInCategoryDialog(
    categoryName: String,
    onDismiss: () -> Unit,
    onDeleteAllFeeds: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalFeedFlowStrings.current
    AlertDialog(
        modifier = modifier,
        onDismissRequest = onDismiss,
        title = { Text(strings.deleteAllFeedsInNamedCategoryTitle(categoryName)) },
        text = { Text(strings.deleteAllFeedsConfirmationMessage) },
        confirmButton = {
            TextButton(onClick = onDeleteAllFeeds) {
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

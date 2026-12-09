package com.prof18.feedflow.android.ui.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings
import com.prof18.feedflow.android.ui.utils.PreviewTheme
import com.prof18.feedflow.android.ui.utils.exposeTestTagsAsResourceIds

@Composable
fun ConfirmationDialog(
    title: String,
    message: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmButtonText: String,
    modifier: Modifier = Modifier,
    dismissButtonText: String = LocalFeedFlowStrings.current.cancelButton,
    isDestructive: Boolean = false,
    confirmButtonTestTag: String? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = title)
        },
        text = {
            Text(text = message)
        },
        confirmButton = {
            TextButton(
                modifier = if (confirmButtonTestTag != null) Modifier.testTag(confirmButtonTestTag) else Modifier,
                onClick = {
                    onConfirm()
                    onDismiss()
                },
                colors = if (isDestructive) {
                    ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    )
                } else {
                    ButtonDefaults.textButtonColors()
                },
            ) {
                Text(confirmButtonText)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
            ) {
                Text(dismissButtonText)
            }
        },
        modifier = if (confirmButtonTestTag != null) modifier.exposeTestTagsAsResourceIds() else modifier,
    )
}

@Preview
@Composable
private fun ConfirmationDialogPreview() {
    PreviewTheme {
        ConfirmationDialog(
            title = "Delete Article",
            message = "Are you sure you want to delete this article? This action cannot be undone.",
            onConfirm = {},
            onDismiss = {},
            confirmButtonText = "Delete",
        )
    }
}

@Preview
@Composable
private fun ConfirmationDialogDestructivePreview() {
    PreviewTheme {
        ConfirmationDialog(
            title = "Clear All Data",
            message = "This will permanently delete all downloaded articles and cached data.",
            onConfirm = {},
            onDismiss = {},
            confirmButtonText = "Clear",
            isDestructive = true,
        )
    }
}

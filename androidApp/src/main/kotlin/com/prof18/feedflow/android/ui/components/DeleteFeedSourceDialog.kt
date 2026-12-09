package com.prof18.feedflow.android.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings

@Composable
fun DeleteFeedSourceDialog(
    feedName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    isDeleting: Boolean = false,
) {
    val strings = LocalFeedFlowStrings.current
    AlertDialog(
        onDismissRequest = {
            if (!isDeleting) onDismiss()
        },
        title = { Text(strings.deleteNamedTitle(feedName)) },
        text = { Text(strings.deleteFeedConfirmationMessage) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = !isDeleting,
            ) {
                if (isDeleting) {
                    CircularProgressIndicator(
                        color = LocalContentColor.current,
                        modifier = Modifier.size(ButtonDefaults.IconSize),
                    )
                } else {
                    Text(
                        text = strings.deleteFeed,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isDeleting,
            ) {
                Text(strings.cancelButton)
            }
        },
    )
}

package com.prof18.feedflow.android.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import com.prof18.feedflow.android.ui.components.ConfirmationDialog
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings
import com.prof18.feedflow.android.ui.utils.PreviewTheme

@Composable
fun ConfirmationSettingItem(
    title: String,
    dialogTitle: String,
    dialogMessage: String,
    onConfirm: () -> Unit,
    confirmButtonText: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    dismissButtonText: String = LocalFeedFlowStrings.current.cancelButton,
    isDestructive: Boolean = true,
    supportingText: String? = null,
) {
    var showDialog by remember { mutableStateOf(false) }

    SettingItem(
        title = title,
        icon = icon,
        onClick = { showDialog = true },
        modifier = modifier,
        isDestructive = isDestructive,
        supportingText = supportingText,
    )

    if (showDialog) {
        ConfirmationDialog(
            title = dialogTitle,
            message = dialogMessage,
            onConfirm = onConfirm,
            onDismiss = { showDialog = false },
            confirmButtonText = confirmButtonText,
            dismissButtonText = dismissButtonText,
            isDestructive = isDestructive,
        )
    }
}

@Preview
@Composable
private fun ConfirmationSettingItemPreview() {
    PreviewTheme {
        ConfirmationSettingItem(
            title = "Clear Downloaded Articles",
            icon = Icons.Outlined.DeleteSweep,
            dialogTitle = "Clear Downloaded Articles",
            dialogMessage = "This will delete all downloaded article content. This action cannot be undone.",
            onConfirm = {},
            confirmButtonText = "Delete",
        )
    }
}

@Preview
@Composable
private fun ConfirmationSettingItemCachePreview() {
    PreviewTheme {
        ConfirmationSettingItem(
            title = "Clear Image Cache",
            icon = Icons.Outlined.Image,
            dialogTitle = "Clear Image Cache",
            dialogMessage = "This will clear all cached images. Images will be re-downloaded when needed.",
            onConfirm = {},
            confirmButtonText = "Clear",
            isDestructive = true,
        )
    }
}

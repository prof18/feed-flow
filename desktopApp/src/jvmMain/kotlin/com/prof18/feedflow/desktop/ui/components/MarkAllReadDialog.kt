package com.prof18.feedflow.desktop.ui.components

import androidx.compose.runtime.Composable
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.desktop.ui.LocalFeedFlowStrings
import com.prof18.feedflow.shared.presentation.model.markAllReadConfirmationTitle

@Composable
internal fun MarkAllReadDialog(
    feedFilter: FeedFilter?,
    onDismiss: () -> Unit,
    onConfirm: (FeedFilter) -> Unit,
) {
    if (feedFilter != null) {
        val strings = LocalFeedFlowStrings.current
        ConfirmationDialog(
            title = strings.markAllReadConfirmationTitle(feedFilter),
            message = strings.markAllReadConfirmationMessage,
            onConfirm = { onConfirm(feedFilter) },
            onDismiss = onDismiss,
            confirmLabel = strings.menuMarkAsRead,
        )
    }
}

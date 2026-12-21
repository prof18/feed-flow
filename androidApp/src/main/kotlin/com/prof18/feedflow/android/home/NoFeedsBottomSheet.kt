package com.prof18.feedflow.android.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import com.prof18.feedflow.android.ui.feedsuggestions.FeedSuggestionsE2eIds
import com.prof18.feedflow.android.ui.preview.PreviewPhone
import com.prof18.feedflow.android.ui.style.Spacing
import com.prof18.feedflow.android.ui.theme.FeedFlowTheme
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings

@Composable
internal fun NoFeedsBottomSheet(
    onDismissRequest: () -> Unit,
    onFeedSuggestionsClick: () -> Unit,
    onImportExportClick: () -> Unit,
    onAccountsClick: () -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState(),
) {
    val strings = LocalFeedFlowStrings.current
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(bottom = Spacing.regular),
        ) {
            Text(
                modifier = Modifier.padding(horizontal = Spacing.regular, vertical = Spacing.small),
                text = strings.otherWaysToStartButton,
                style = MaterialTheme.typography.titleMedium,
            )
            NoFeedsOption(
                modifier = Modifier.testTag(FeedSuggestionsE2eIds.EMPTY_STATE_BUTTON),
                icon = Icons.Outlined.Lightbulb,
                text = strings.feedSuggestionsLink,
                onClick = onFeedSuggestionsClick,
            )
            NoFeedsOption(
                icon = Icons.Default.FileDownload,
                text = strings.importFromOpmlButton,
                onClick = onImportExportClick,
            )
            NoFeedsOption(
                icon = Icons.Default.Sync,
                text = strings.syncWithAccountButton,
                onClick = onAccountsClick,
            )
        }
    }
}

@Composable
private fun NoFeedsOption(
    icon: ImageVector,
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ListItem(
        modifier = modifier.clickable(onClick = onClick),
        leadingContent = {
            Icon(
                imageVector = icon,
                contentDescription = null,
            )
        },
        headlineContent = { Text(text) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

@PreviewPhone
@Composable
private fun NoFeedsBottomSheetPreview() {
    FeedFlowTheme {
        NoFeedsBottomSheet(
            onDismissRequest = {},
            onFeedSuggestionsClick = {},
            onImportExportClick = {},
            onAccountsClick = {},
        )
    }
}

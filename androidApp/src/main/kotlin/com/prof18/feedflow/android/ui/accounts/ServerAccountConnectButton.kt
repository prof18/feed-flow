package com.prof18.feedflow.android.ui.accounts

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.prof18.feedflow.android.ui.style.Spacing
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings

@Composable
fun ServerAccountConnectButton(
    isLoginLoading: Boolean,
    hasLocalSubscriptions: Boolean,
    onConnectClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalFeedFlowStrings.current

    Column(modifier = modifier.fillMaxWidth()) {
        if (hasLocalSubscriptions) {
            Text(
                text = strings.serverAccountSubscriptionsWarning,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = Spacing.small),
            )
        }

        AccountConnectButton(
            onClick = onConnectClick,
            isLoading = isLoginLoading,
        )
    }
}

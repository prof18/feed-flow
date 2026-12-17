package com.prof18.feedflow.android.ui.accounts

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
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

        Button(
            onClick = onConnectClick,
            modifier = Modifier
                .testTag(AccountE2eIds.CONNECT_BUTTON)
                .fillMaxWidth(),
            enabled = !isLoginLoading,
        ) {
            if (isLoginLoading) {
                CircularProgressIndicator(color = LocalContentColor.current)
            } else {
                Text(strings.accountConnectButton)
            }
        }
    }
}

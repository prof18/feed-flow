package com.prof18.feedflow.android.ui.accounts

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings

@Composable
fun AccountConnectButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String = LocalFeedFlowStrings.current.accountConnectButton,
    isLoading: Boolean = false,
) {
    Button(
        onClick = onClick,
        modifier = modifier
            .testTag(AccountE2eIds.CONNECT_BUTTON)
            .fillMaxWidth(),
        enabled = !isLoading,
    ) {
        if (isLoading) {
            CircularProgressIndicator(color = LocalContentColor.current)
        } else {
            Text(label)
        }
    }
}

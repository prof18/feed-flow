package com.prof18.feedflow.android.ui.accounts

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.prof18.feedflow.android.ui.style.Spacing
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings
import com.prof18.feedflow.core.model.SignedInAccount

@Composable
fun SignedInAccountLines(
    account: SignedInAccount,
    modifier: Modifier = Modifier,
) {
    val strings = LocalFeedFlowStrings.current
    Column(
        modifier = modifier
            .padding(horizontal = Spacing.regular)
            .padding(top = Spacing.small),
    ) {
        Text(
            text = strings.accountSignedInAs(account.username),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.testTag(AccountE2eIds.SIGNED_IN_LABEL),
        )
        account.serverHost?.let { host ->
            Text(
                text = strings.accountServerHost(host),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

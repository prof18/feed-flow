package com.prof18.feedflow.android.ui.accounts

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import com.prof18.feedflow.android.ui.style.Spacing
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings
import com.prof18.feedflow.core.model.SignedInAccount
import com.prof18.feedflow.core.utils.valueStartIn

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
            text = sentenceWithBoldValue(account.username, strings.accountSignedInAs),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.testTag(AccountE2eIds.SIGNED_IN_LABEL),
        )
        account.serverHost?.let { host ->
            Text(
                text = sentenceWithBoldValue(host, strings.accountServerHost),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

private fun sentenceWithBoldValue(value: String, sentence: (String) -> String): AnnotatedString =
    buildAnnotatedString {
        append(sentence(value))
        valueStartIn(sentence)?.let { start ->
            addStyle(SpanStyle(fontWeight = FontWeight.Bold), start, start + value.length)
        }
    }

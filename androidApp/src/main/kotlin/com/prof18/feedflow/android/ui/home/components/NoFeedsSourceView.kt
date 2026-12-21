package com.prof18.feedflow.android.ui.home.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.prof18.feedflow.android.ui.feedsuggestions.FeedSuggestionsE2eIds
import com.prof18.feedflow.android.ui.style.Spacing
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings

@Composable
fun NoFeedsSourceView(
    onAddFeedClick: () -> Unit,
    onOtherWaysToStartClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalFeedFlowStrings.current
    Column(
        modifier = modifier
            .fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = strings.noFeedsYetTitle,
            style = MaterialTheme.typography.titleMedium,
        )
        Button(
            modifier = Modifier.padding(top = Spacing.regular),
            onClick = onAddFeedClick,
        ) {
            Text(strings.addFeed)
        }
        TextButton(
            modifier = Modifier
                .testTag(FeedSuggestionsE2eIds.EMPTY_STATE_OPTIONS_BUTTON)
                .padding(top = Spacing.small),
            onClick = onOtherWaysToStartClick,
        ) {
            Text(strings.otherWaysToStartButton)
        }
    }
}

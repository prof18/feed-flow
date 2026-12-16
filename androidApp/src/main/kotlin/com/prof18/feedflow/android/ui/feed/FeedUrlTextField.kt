package com.prof18.feedflow.android.ui.feed

import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings

@Composable
internal fun FeedUrlTextField(
    feedUrl: String,
    showError: Boolean,
    errorMessage: String,
    onFeedUrlUpdated: (String) -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = FeedFormE2eIds.ADD_FEED_URL_INPUT,
    onDone: () -> Unit = {},
) {
    OutlinedTextField(
        modifier = modifier.testTag(testTag),
        label = {
            Text(text = LocalFeedFlowStrings.current.feedUrl)
        },
        isError = showError,
        supportingText = if (showError) {
            {
                Text(
                    text = errorMessage,
                )
            }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Uri,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(
            onDone = {
                defaultKeyboardAction(ImeAction.Done)
                onDone()
            },
        ),
        value = feedUrl,
        onValueChange = {
            onFeedUrlUpdated(it)
        },
        placeholder = {
            Text(
                LocalFeedFlowStrings.current.feedUrlPlaceholder,
                maxLines = 1,
            )
        },
        maxLines = 1,
    )
}

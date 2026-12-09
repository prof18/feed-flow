package com.prof18.feedflow.android.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.prof18.feedflow.android.ui.components.ConfirmationDialog
import com.prof18.feedflow.android.ui.components.LoadingSpinner
import com.prof18.feedflow.android.ui.components.rememberLoadingPhase
import com.prof18.feedflow.android.ui.style.Spacing
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings
import com.prof18.feedflow.shared.presentation.LoadingPhase
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

@Composable
fun BlockedWordsContent(
    keywords: ImmutableList<String>,
    onAddWord: (String) -> Unit,
    onRemoveWord: (String) -> Unit,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
    bottomPadding: Dp = 0.dp,
) {
    val loadingPhase = rememberLoadingPhase(isLoading)
    var wordToRemove by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier.padding(Spacing.regular),
        verticalArrangement = Arrangement.spacedBy(Spacing.regular),
    ) {
        Text(
            text = LocalFeedFlowStrings.current.blockedWordsDescription,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        AddWordInput(onAddWord = onAddWord)

        if (loadingPhase == LoadingPhase.Spinner) {
            LoadingSpinner(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Spacing.regular),
            )
        } else if (loadingPhase == LoadingPhase.Pending) {
            // Loading briefly: render nothing so the empty state doesn't flash.
        } else if (keywords.isEmpty()) {
            Text(
                text = LocalFeedFlowStrings.current.blockedWordsEmptyState,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Spacing.regular),
            )
        } else {
            LazyColumn {
                itemsIndexed(keywords, key = { _, word -> word }) { index, word ->
                    WordItem(
                        word = word,
                        onRemove = { wordToRemove = word },
                        showDivider = index < keywords.size - 1,
                    )
                }

                item {
                    Spacer(modifier = Modifier.height(bottomPadding))
                }
            }
        }
    }

    wordToRemove?.let { word ->
        val strings = LocalFeedFlowStrings.current
        ConfirmationDialog(
            title = strings.removeBlockedWordConfirmationTitle,
            message = strings.removeBlockedWordConfirmationMessage(word),
            confirmButtonText = strings.removeBlockedWordButton,
            isDestructive = true,
            confirmButtonTestTag = BlockedWordsE2eIds.REMOVE_CONFIRM_BUTTON,
            onConfirm = { onRemoveWord(word) },
            onDismiss = { wordToRemove = null },
        )
    }
}

@Composable
private fun AddWordInput(
    onAddWord: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var wordText by remember { mutableStateOf("") }

    val addWord = {
        val trimmedText = wordText.trim()
        if (trimmedText.isNotEmpty()) {
            onAddWord(trimmedText)
            wordText = ""
        }
    }

    OutlinedTextField(
        value = wordText,
        onValueChange = { wordText = it },
        placeholder = {
            Text(
                text = LocalFeedFlowStrings.current.addWordPlaceholder,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailingIcon = {
            if (wordText.trim().isNotEmpty()) {
                IconButton(
                    modifier = Modifier.testTag(BlockedWordsE2eIds.ADD_BUTTON),
                    onClick = addWord,
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = LocalFeedFlowStrings.current.addWordPlaceholder,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        },
        keyboardOptions = KeyboardOptions(
            imeAction = ImeAction.Done,
            keyboardType = KeyboardType.Text,
            capitalization = KeyboardCapitalization.None,
        ),
        keyboardActions = KeyboardActions(
            onDone = { addWord() },
        ),
        singleLine = true,
        modifier = modifier
            .testTag(BlockedWordsE2eIds.INPUT)
            .fillMaxWidth(),
    )
}

@Composable
private fun WordItem(
    word: String,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    showDivider: Boolean = true,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .testTag(BlockedWordsE2eIds.row(word))
                .fillMaxWidth()
                .padding(vertical = Spacing.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = word,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )

            IconButton(
                modifier = Modifier.testTag(BlockedWordsE2eIds.deleteButton(word)),
                onClick = onRemove,
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = LocalFeedFlowStrings.current.removeBlockedWord(word),
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }

        if (showDivider) {
            HorizontalDivider()
        }
    }
}

@Preview
@Composable
private fun BlockedKeywordsEmptyPreview() {
    BlockedWordsContent(
        keywords = emptyList<String>().toImmutableList(),
        onAddWord = {},
        onRemoveWord = {},
    )
}

@Preview
@Composable
private fun BlockedKeywordsPopulatedPreview() {
    BlockedWordsContent(
        keywords = listOf("politics", "crypto", "sports", "another", "test").toImmutableList(),
        onAddWord = {},
        onRemoveWord = {},
    )
}

package com.prof18.feedflow.android.ui.settings

import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.prof18.feedflow.android.ui.theme.FeedFlowTheme
import com.prof18.feedflow.android.ui.utils.ProvideFeedFlowStrings
import com.prof18.feedflow.android.ui.utils.rememberFeedFlowStrings
import com.prof18.feedflow.i18n.EnFeedFlowStrings
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BlockedWordsContentTest {
    @get:Rule
    val compose = createComposeRule()

    private val removed = mutableListOf<String>()

    @Test
    fun removingAWordAsksForConfirmationFirst() {
        setContent()

        compose.onNodeWithTag(BlockedWordsE2eIds.deleteButton("pixel")).performClick()

        compose.onNodeWithText(EnFeedFlowStrings.removeBlockedWordConfirmationTitle).assertExists()
        assertEquals(emptyList<String>(), removed)

        compose.onNodeWithTag(BlockedWordsE2eIds.REMOVE_CONFIRM_BUTTON).performClick()

        assertEquals(listOf("pixel"), removed)
    }

    @Test
    fun cancellingTheConfirmationKeepsTheWord() {
        setContent()

        compose.onNodeWithTag(BlockedWordsE2eIds.deleteButton("pixel")).performClick()
        compose.onNodeWithText(EnFeedFlowStrings.cancelButton).performClick()

        compose.onNodeWithText(EnFeedFlowStrings.removeBlockedWordConfirmationTitle).assertDoesNotExist()
        assertEquals(emptyList<String>(), removed)
    }

    @Test
    fun iconButtonsHaveLabels() {
        setContent()

        compose.onNodeWithTag(BlockedWordsE2eIds.deleteButton("pixel"))
            .assertContentDescriptionEquals(EnFeedFlowStrings.removeBlockedWord("pixel"))

        compose.onNodeWithTag(BlockedWordsE2eIds.INPUT).performTextInput("crypto")
        compose.onNodeWithTag(BlockedWordsE2eIds.ADD_BUTTON)
            .assertContentDescriptionEquals(EnFeedFlowStrings.addWordPlaceholder)
    }

    private fun setContent() {
        compose.setContent {
            FeedFlowTheme {
                ProvideFeedFlowStrings(rememberFeedFlowStrings()) {
                    BlockedWordsContent(
                        keywords = persistentListOf("pixel"),
                        onAddWord = {},
                        onRemoveWord = removed::add,
                    )
                }
            }
        }
    }
}

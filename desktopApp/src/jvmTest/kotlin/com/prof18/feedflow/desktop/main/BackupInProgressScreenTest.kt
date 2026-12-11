package com.prof18.feedflow.desktop.main

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import com.prof18.feedflow.desktop.ui.LocalFeedFlowStrings
import com.prof18.feedflow.i18n.EnFeedFlowStrings
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals

class BackupInProgressScreenTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `Quit now shows after the delay and quits`() {
        var quits = 0
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CompositionLocalProvider(LocalFeedFlowStrings provides EnFeedFlowStrings) {
                BackupInProgressScreen(isDarkTheme = false, useOledTheme = false, onQuitNow = { quits++ })
            }
        }
        rule.onNodeWithTag(QUIT_NOW_TAG).assertDoesNotExist()

        rule.mainClock.advanceTimeBy(BEFORE_DELAY_MS)
        rule.onNodeWithTag(QUIT_NOW_TAG).assertDoesNotExist()

        rule.mainClock.advanceTimeBy(PAST_DELAY_MS)
        rule.onNodeWithTag(QUIT_NOW_TAG, useUnmergedTree = false)
            .assertTextEquals(EnFeedFlowStrings.desktopQuitNow)
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        rule.runOnIdle { assertEquals(1, quits) }
    }

    private companion object {
        const val BEFORE_DELAY_MS = 4_900L
        const val PAST_DELAY_MS = 200L
    }
}

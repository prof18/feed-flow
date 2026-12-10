package com.prof18.feedflow.desktop.reaadermode

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.dp
import com.prof18.feedflow.desktop.ui.LocalReduceMotion
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ReaderKeyboardScrollComposeTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `reader keys scroll the article`() {
        val scrollState = ScrollState(0)
        rule.setContent {
            CompositionLocalProvider(LocalReduceMotion provides true) {
                val readerScrollKeys = rememberReaderScrollKeys(scrollState, enabled = true)
                Box(
                    Modifier.size(width = 400.dp, height = 300.dp)
                        .testTag(TAG)
                        .onKeyEvent(readerScrollKeys)
                        .focusable(),
                ) {
                    Column(Modifier.verticalScroll(scrollState)) {
                        repeat(LINE_COUNT) { BasicText("Line $it", Modifier.height(40.dp)) }
                    }
                }
            }
        }
        val reader = rule.onNodeWithTag(TAG)
        reader.requestFocus()

        reader.performKeyInput { pressKey(Key.PageDown) }
        rule.runOnIdle { assertTrue(scrollState.value > 0) }
        reader.performKeyInput { pressKey(Key.MoveEnd) }
        rule.runOnIdle { assertEquals(scrollState.maxValue, scrollState.value) }
        reader.performKeyInput { pressKey(Key.MoveHome) }
        rule.runOnIdle { assertEquals(0, scrollState.value) }
        reader.performKeyInput { pressKey(Key.Spacebar) }
        rule.runOnIdle { assertTrue(scrollState.value > 0) }
        reader.performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.Spacebar) } }
        rule.runOnIdle { assertEquals(0, scrollState.value) }
    }

    private companion object {
        const val TAG = "reader-keys"
        const val LINE_COUNT = 40
    }
}

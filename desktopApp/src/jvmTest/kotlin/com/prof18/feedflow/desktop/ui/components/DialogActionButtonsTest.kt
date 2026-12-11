package com.prof18.feedflow.desktop.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.prof18.feedflow.core.utils.DesktopOS
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertTrue

class DialogActionButtonsTest {
    @get:Rule
    val rule = createComposeRule()

    private val os = mutableStateOf(DesktopOS.WINDOWS)

    @Test
    fun `Windows puts the primary button before Cancel`() {
        render(DesktopOS.WINDOWS)
        assertTrue(left("primary") < left("cancel"))
    }

    @Test
    fun `macOS and Linux put Cancel before the primary button`() {
        render(DesktopOS.MAC)
        assertTrue(left("cancel") < left("primary"))
        rule.runOnIdle { os.value = DesktopOS.LINUX }
        rule.waitForIdle()
        assertTrue(left("cancel") < left("primary"))
    }

    @Test
    fun `a missing Cancel leaves only the primary button`() {
        rule.setContent {
            Row { DialogActionButtons(cancel = null, primary = { Slot("primary") }, os = DesktopOS.WINDOWS) }
        }
        rule.onNodeWithTag("primary").assertExists()
        rule.onNodeWithTag("cancel").assertDoesNotExist()
    }

    private fun render(initial: DesktopOS) {
        os.value = initial
        rule.setContent {
            Row { DialogActionButtons(cancel = { Slot("cancel") }, primary = { Slot("primary") }, os = os.value) }
        }
    }

    private fun left(tag: String): Float = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.left

    @Composable
    private fun Slot(tag: String) {
        Spacer(Modifier.size(10.dp).testTag(tag))
    }
}

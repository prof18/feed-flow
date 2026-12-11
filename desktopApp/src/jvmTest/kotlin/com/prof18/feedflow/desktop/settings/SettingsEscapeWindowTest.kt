@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package com.prof18.feedflow.desktop.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeDialog
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.requestFocus
import com.prof18.feedflow.desktop.ui.LocalFeedFlowStrings
import com.prof18.feedflow.desktop.ui.components.FeedFlowTheme
import com.prof18.feedflow.i18n.EnFeedFlowStrings
import org.jetbrains.jewel.ui.component.OutlinedButton
import org.jetbrains.jewel.ui.component.Text
import org.junit.Rule
import org.junit.Test
import java.awt.Component
import java.awt.Container
import java.awt.Window
import java.awt.event.KeyEvent
import javax.swing.SwingUtilities
import kotlin.test.assertEquals

class SettingsEscapeWindowTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `Escape on a subpage goes back and keeps Settings open`() {
        val result = pressEscape(withBackLink = true, isMacOs = false, hasUnsavedInput = false)
        assertEquals(1, result.backs)
        assertEquals(0, result.closes)
    }

    @Test
    fun `Escape on a top level page keeps Settings open on macOS`() {
        val result = pressEscape(withBackLink = false, isMacOs = true, hasUnsavedInput = false)
        assertEquals(0, result.closes)
    }

    @Test
    fun `Escape on a top level page keeps Settings open while a draft holds text`() {
        val result = pressEscape(withBackLink = false, isMacOs = false, hasUnsavedInput = true)
        assertEquals(0, result.closes)
    }

    @Test
    fun `Escape on a top level page closes Settings on Windows and Linux`() {
        val result = pressEscape(withBackLink = false, isMacOs = false, hasUnsavedInput = false)
        assertEquals(1, result.closes)
    }

    private fun pressEscape(withBackLink: Boolean, isMacOs: Boolean, hasUnsavedInput: Boolean): Result {
        var closes = 0
        var backs = 0
        val dispatcher = SettingsBackDispatcher()
        rule.setContent {
            CompositionLocalProvider(
                LocalFeedFlowStrings provides EnFeedFlowStrings,
                LocalSettingsBackDispatcher provides dispatcher,
            ) {
                FeedFlowTheme(darkTheme = false, useOledTheme = false) {
                    DesktopSettingsDialog(
                        onCloseRequest = { closes++ },
                        onKeyEvent = settingsEscapeKeyHandler(
                            searchState = TextFieldState(),
                            backDispatcher = dispatcher,
                            isMacOs = isMacOs,
                            hasUnsavedInput = { hasUnsavedInput },
                            onClose = { closes++ },
                        ),
                    ) {
                        Column {
                            if (withBackLink) SettingsBackLink(label = "Feeds", onBack = { backs++ })
                            OutlinedButton(onClick = {}, modifier = Modifier.testTag(FIXTURE_TAG)) {
                                Text("Settings Escape fixture")
                            }
                        }
                    }
                }
            }
        }
        rule.waitUntilExactlyOneExists(hasTestTag(FIXTURE_TAG), timeoutMillis = 5_000)
        rule.onNodeWithTag(FIXTURE_TAG).requestFocus()
        press(dialog(EnFeedFlowStrings.settingsTitle), KeyEvent.VK_ESCAPE)
        return rule.runOnIdle { Result(closes = closes, backs = backs) }
    }

    private fun dialog(title: String): ComposeDialog = Window.getWindows().filterIsInstance<ComposeDialog>().single {
        it.isShowing && it.title == title
    }

    private fun press(window: ComposeDialog, key: Int) {
        SwingUtilities.invokeAndWait {
            val input = descendants(window).single { component ->
                component.keyListeners.any { it.javaClass.name.contains("ComposeSceneMediator") }
            }
            listOf(KeyEvent.KEY_PRESSED, KeyEvent.KEY_RELEASED).forEach { type ->
                val event = KeyEvent(input, type, System.currentTimeMillis(), 0, key)
                input.keyListeners.forEach { listener ->
                    if (type == KeyEvent.KEY_PRESSED) listener.keyPressed(event) else listener.keyReleased(event)
                }
            }
        }
        rule.waitForIdle()
    }

    private fun descendants(component: Component): Sequence<Component> = sequence {
        yield(component)
        if (component is Container) component.components.forEach { yieldAll(descendants(it)) }
    }

    private data class Result(val closes: Int, val backs: Int)

    private companion object {
        const val FIXTURE_TAG = "settings-escape-window-fixture"
    }
}

package com.prof18.feedflow.desktop.ui.components

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.awt.ComposeDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.prof18.feedflow.desktop.feedsuggestions.FeedSuggestionsWindow
import com.prof18.feedflow.desktop.settings.DesktopSettingsDialog
import com.prof18.feedflow.desktop.ui.LocalFeedFlowStrings
import com.prof18.feedflow.i18n.EnFeedFlowStrings
import org.jetbrains.jewel.ui.component.Text
import org.junit.Rule
import org.junit.Test
import java.awt.Dialog.ModalityType
import java.awt.Window
import kotlin.test.assertEquals

class DialogModalityTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `Settings opens modeless`() {
        rule.setContent {
            Fixture {
                DesktopSettingsDialog(onCloseRequest = {}) { Text("Settings fixture") }
            }
        }
        rule.waitForIdle()
        assertEquals(ModalityType.MODELESS, awaitDialog(EnFeedFlowStrings.settingsTitle).modalityType)
    }

    @Test
    fun `Feed suggestions opens modeless`() {
        rule.setContent {
            Fixture {
                FeedSuggestionsWindow(onCloseRequest = {}) { Text("Suggestions fixture") }
            }
        }
        rule.waitForIdle()
        assertEquals(ModalityType.MODELESS, awaitDialog(EnFeedFlowStrings.feedSuggestionsTitle).modalityType)
    }

    @Test
    fun `a plain dialog stays document modal`() {
        rule.setContent {
            Fixture {
                Dialog(title = "Fixture", onCloseRequest = {}) { Text("Plain fixture") }
            }
        }
        rule.waitForIdle()
        assertEquals(ModalityType.DOCUMENT_MODAL, awaitDialog("Fixture").modalityType)
    }

    @androidx.compose.runtime.Composable
    private fun Fixture(content: @androidx.compose.runtime.Composable () -> Unit) {
        CompositionLocalProvider(LocalFeedFlowStrings provides EnFeedFlowStrings) {
            FeedFlowTheme(darkTheme = false, useOledTheme = false) { content() }
        }
    }

    private fun awaitDialog(title: String): ComposeDialog {
        rule.waitUntil(timeoutMillis = 5_000) { findDialog(title) != null }
        return requireNotNull(findDialog(title))
    }

    private fun findDialog(title: String): ComposeDialog? =
        Window.getWindows().filterIsInstance<ComposeDialog>().singleOrNull { it.isShowing && it.title == title }
}

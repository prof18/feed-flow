package com.prof18.feedflow.desktop.settings

import androidx.compose.ui.text.input.TextFieldValue
import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.desktop.accounts.AccountDrafts
import com.prof18.feedflow.desktop.accounts.CredentialsState
import kotlinx.coroutines.test.TestScope
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SettingsEscapeTest {
    @Test
    fun `a search query is cleared first`() {
        everyCombination { canGoBack, isMacOs, hasUnsavedInput ->
            assertEquals(
                SettingsEscapeAction.ClearSearch,
                settingsEscapeAction(hasSearchQuery = true, canGoBack, isMacOs, hasUnsavedInput),
            )
        }
    }

    @Test
    fun `a subpage goes back before anything closes`() {
        listOf(true, false).forEach { isMacOs ->
            listOf(true, false).forEach { hasUnsavedInput ->
                assertEquals(
                    SettingsEscapeAction.Back,
                    settingsEscapeAction(hasSearchQuery = false, canGoBack = true, isMacOs, hasUnsavedInput),
                )
            }
        }
    }

    @Test
    fun `a top level page on macOS ignores Escape`() {
        listOf(true, false).forEach { hasUnsavedInput ->
            assertEquals(
                SettingsEscapeAction.Ignore,
                settingsEscapeAction(hasSearchQuery = false, canGoBack = false, isMacOs = true, hasUnsavedInput),
            )
        }
    }

    @Test
    fun `a top level page elsewhere keeps Settings open while a draft holds text`() {
        assertEquals(
            SettingsEscapeAction.Ignore,
            settingsEscapeAction(hasSearchQuery = false, canGoBack = false, isMacOs = false, hasUnsavedInput = true),
        )
    }

    @Test
    fun `a top level page elsewhere closes Settings when nothing was typed`() {
        assertEquals(
            SettingsEscapeAction.Close,
            settingsEscapeAction(hasSearchQuery = false, canGoBack = false, isMacOs = false, hasUnsavedInput = false),
        )
    }

    @Test
    fun `account drafts report typed text in any field`() {
        val fields: List<(CredentialsState) -> Unit> = listOf(
            { it.serverUrl = TextFieldValue("a") },
            { it.username = TextFieldValue("a") },
            { it.password = TextFieldValue("a") },
            { it.authCode = TextFieldValue("a") },
        )
        fields.forEach { type ->
            val drafts = AccountDrafts(TestScope())
            assertFalse(drafts.hasUnsavedInput())
            val draft = drafts.forAccount(SyncAccounts.MINIFLUX)
            assertFalse(drafts.hasUnsavedInput())
            type(draft)
            assertTrue(drafts.hasUnsavedInput())
        }
    }

    private fun everyCombination(block: (Boolean, Boolean, Boolean) -> Unit) {
        val values = listOf(true, false)
        values.forEach { a -> values.forEach { b -> values.forEach { c -> block(a, b, c) } } }
    }
}

package com.prof18.feedflow.desktop.shortcuts

import com.prof18.feedflow.core.utils.DesktopOS
import com.prof18.feedflow.i18n.EnFeedFlowStrings
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class KeyboardShortcutSectionsTest {
    @Test
    fun `menu rows show the accelerator of the running OS`() {
        assertEquals(listOf("⇧⌘A"), keysOf(DesktopOS.MAC, EnFeedFlowStrings.markAllReadButton))
        assertEquals(listOf("Ctrl+Shift+A"), keysOf(DesktopOS.WINDOWS, EnFeedFlowStrings.markAllReadButton))
    }

    @Test
    fun `rows without a shortcut on the running OS are left out`() {
        assertNull(keysOf(DesktopOS.WINDOWS, EnFeedFlowStrings.menuQuit))
        assertNull(keysOf(DesktopOS.WINDOWS, EnFeedFlowStrings.menuMinimize))
        assertEquals(listOf("Ctrl+Q"), keysOf(DesktopOS.LINUX, EnFeedFlowStrings.menuQuit))
        assertEquals(listOf("⌘M"), keysOf(DesktopOS.MAC, EnFeedFlowStrings.menuMinimize))
    }

    @Test
    fun `Command W closes the main window on macOS only`() {
        assertEquals(listOf("⌘W"), keysOf(DesktopOS.MAC, EnFeedFlowStrings.shortcutsCloseWindow))
        assertNull(keysOf(DesktopOS.WINDOWS, EnFeedFlowStrings.shortcutsCloseWindow))
        assertEquals(listOf("Ctrl+W"), keysOf(DesktopOS.WINDOWS, EnFeedFlowStrings.shortcutsCloseSecondaryWindow))
    }

    @Test
    fun `Escape closes Settings everywhere but macOS`() {
        assertEquals(listOf("Esc"), keysOf(DesktopOS.MAC, EnFeedFlowStrings.shortcutsCloseDialog))
        assertNull(keysOf(DesktopOS.LINUX, EnFeedFlowStrings.shortcutsCloseDialog))
        assertEquals(listOf("Esc"), keysOf(DesktopOS.LINUX, EnFeedFlowStrings.shortcutsCloseDialogOrWindow))
    }

    @Test
    fun `reader top and bottom by modifier exist on macOS only`() {
        assertEquals(
            listOf("Home", "End", "⌘↑", "⌘↓"),
            keysOf(DesktopOS.MAC, EnFeedFlowStrings.shortcutsReaderEnds),
        )
        assertEquals(listOf("Home", "End"), keysOf(DesktopOS.LINUX, EnFeedFlowStrings.shortcutsReaderEnds))
    }

    private fun keysOf(os: DesktopOS, description: String): List<String>? =
        keyboardShortcutSections(os, EnFeedFlowStrings)
            .flatMap { it.rows }
            .singleOrNull { it.description == description }
            ?.keys
}

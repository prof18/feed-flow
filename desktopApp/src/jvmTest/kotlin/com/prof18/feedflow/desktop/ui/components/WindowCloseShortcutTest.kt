package com.prof18.feedflow.desktop.ui.components

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WindowCloseShortcutTest {

    @Test
    fun `Cmd+W closes on macOS`() {
        assertTrue(shortcut(meta = true, isMacOs = true))
    }

    @Test
    fun `Ctrl+W closes off macOS`() {
        assertTrue(shortcut(ctrl = true, isMacOs = false))
    }

    @Test
    fun `Ctrl+W does nothing on macOS`() {
        assertFalse(shortcut(ctrl = true, isMacOs = true))
    }

    @Test
    fun `Meta+W does nothing off macOS`() {
        assertFalse(shortcut(meta = true, isMacOs = false))
    }

    @Test
    fun `extra Shift or Alt does nothing`() {
        assertFalse(shortcut(meta = true, shift = true, isMacOs = true))
        assertFalse(shortcut(ctrl = true, alt = true, isMacOs = false))
    }

    @Test
    fun `key up does nothing`() {
        assertFalse(shortcut(meta = true, isMacOs = true, type = KeyEventType.KeyUp))
    }

    @Test
    fun `another key does nothing`() {
        assertFalse(shortcut(meta = true, isMacOs = true, key = Key.Q))
    }

    @Test
    fun `the main window closes only with Cmd+W on macOS`() {
        assertTrue(mainShortcut(meta = true, isMacOs = true))
        assertFalse(mainShortcut(ctrl = true, isMacOs = false))
        assertFalse(mainShortcut(meta = true, isMacOs = false))
    }

    private fun shortcut(
        meta: Boolean = false,
        ctrl: Boolean = false,
        shift: Boolean = false,
        alt: Boolean = false,
        isMacOs: Boolean,
        type: KeyEventType = KeyEventType.KeyDown,
        key: Key = Key.W,
    ): Boolean = isWindowCloseShortcut(key, type, meta, ctrl, shift, alt, isMacOs)

    private fun mainShortcut(meta: Boolean = false, ctrl: Boolean = false, isMacOs: Boolean): Boolean =
        isMainWindowCloseShortcut(Key.W, KeyEventType.KeyDown, meta, ctrl, false, false, isMacOs)
}

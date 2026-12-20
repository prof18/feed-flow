package com.prof18.feedflow.desktop.shortcuts

import com.prof18.feedflow.core.utils.DesktopOS
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DesktopShortcutLabelTest {
    @Test
    fun `labels use symbols on macOS and Ctrl text elsewhere`() {
        assertEquals("⇧⌘U", DesktopMenuShortcut.ToggleRead.label(DesktopOS.MAC))
        assertEquals("Ctrl+Shift+U", DesktopMenuShortcut.ToggleRead.label(DesktopOS.WINDOWS))
        assertEquals("⌃⌘S", DesktopMenuShortcut.ToggleSidebar.label(DesktopOS.MAC))
        assertEquals("Ctrl+B", DesktopMenuShortcut.ToggleSidebar.label(DesktopOS.LINUX))
        assertEquals("F5", DesktopMenuShortcut.Refresh.label(DesktopOS.WINDOWS))
        assertEquals("⇧⌘↩", DesktopMenuShortcut.ExpandReader.label(DesktopOS.MAC))
        assertEquals("Ctrl+Shift+Enter", DesktopMenuShortcut.ExpandReader.label(DesktopOS.WINDOWS))
    }

    @Test
    fun `Windows has no quit accelerator`() {
        assertNull(DesktopMenuShortcut.Quit.keyShortcut(DesktopOS.WINDOWS))
    }
}

package com.prof18.feedflow.desktop.window

import com.prof18.feedflow.desktop.window.MainWindowVisibility.CloseAction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MainWindowVisibilityTest {

    @Test
    fun `a close request hides the window when it hides on close, and show brings it back`() {
        val visibility = MainWindowVisibility(hidesOnClose = true)

        assertEquals(CloseAction.Hide, visibility.onCloseRequest())
        assertTrue(visibility.isHidden)

        visibility.show()
        assertFalse(visibility.isHidden)
    }

    @Test
    fun `a close request quits when the window does not hide on close`() {
        val visibility = MainWindowVisibility(hidesOnClose = false)

        assertEquals(CloseAction.Quit, visibility.onCloseRequest())
        assertFalse(visibility.isHidden)
    }

    @Test
    fun `a close request during a quit keeps the window visible`() {
        val visibility = MainWindowVisibility(hidesOnClose = true)
        visibility.onCloseRequest()

        visibility.onQuitStarted()

        assertFalse(visibility.isHidden)
        assertEquals(CloseAction.Quit, visibility.onCloseRequest())
        assertFalse(visibility.isHidden)
    }

    @Test
    fun `the showing state follows what AWT reports`() {
        val visibility = MainWindowVisibility(hidesOnClose = true)
        assertFalse(visibility.isShowing)

        visibility.onShown()
        assertTrue(visibility.isShowing)

        visibility.onHidden()
        assertFalse(visibility.isShowing)
    }

    @Test
    fun `secondary windows show only while the main window is on screen and not quitting`() {
        val visibility = MainWindowVisibility(hidesOnClose = true)
        assertFalse(visibility.showsSecondaryWindows)

        visibility.onShown()
        assertTrue(visibility.showsSecondaryWindows)

        visibility.onQuitStarted()
        assertFalse(visibility.showsSecondaryWindows)
    }
}

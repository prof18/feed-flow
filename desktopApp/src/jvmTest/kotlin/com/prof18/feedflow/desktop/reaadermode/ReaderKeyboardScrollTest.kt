package com.prof18.feedflow.desktop.reaadermode

import androidx.compose.ui.input.key.Key
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReaderKeyboardScrollTest {
    private val none = KeyModifiers(shift = false, meta = false, ctrlOrAlt = false)
    private val shift = none.copy(shift = true)
    private val meta = none.copy(meta = true)
    private val ctrlOrAlt = none.copy(ctrlOrAlt = true)

    private fun target(key: Key, modifiers: KeyModifiers = none, current: Int = 500): Int? =
        readerScrollTarget(key, modifiers, current = current, max = 2000, viewport = 600, lineStep = 40)

    @Test
    fun `arrows scroll by a line`() {
        assertEquals(540, target(Key.DirectionDown))
        assertEquals(460, target(Key.DirectionUp))
    }

    @Test
    fun `page keys and space scroll by most of the viewport`() {
        assertEquals(1040, target(Key.PageDown))
        assertEquals(1040, target(Key.Spacebar))
        assertEquals(0, target(Key.PageUp))
        assertEquals(0, target(Key.Spacebar, shift))
        assertEquals(960, target(Key.PageUp, current = 1500))
    }

    @Test
    fun `home end and command arrows jump to either end`() {
        assertEquals(0, target(Key.MoveHome))
        assertEquals(2000, target(Key.MoveEnd))
        assertEquals(0, target(Key.DirectionUp, meta))
        assertEquals(2000, target(Key.DirectionDown, meta))
    }

    @Test
    fun `targets stay inside the content`() {
        assertEquals(2000, target(Key.PageDown, current = 1900))
        assertEquals(0, target(Key.DirectionUp, current = 10))
    }

    @Test
    fun `a key that would not move the content is left to other handlers`() {
        assertNull(target(Key.DirectionDown, current = 2000))
        assertNull(target(Key.MoveHome, current = 0))
    }

    @Test
    fun `menu modifiers and other keys are ignored`() {
        assertNull(target(Key.PageDown, ctrlOrAlt))
        assertNull(target(Key.DirectionDown, ctrlOrAlt))
        assertNull(target(Key.PageDown, meta))
        assertNull(target(Key.DirectionLeft))
        assertNull(target(Key.Enter))
    }
}

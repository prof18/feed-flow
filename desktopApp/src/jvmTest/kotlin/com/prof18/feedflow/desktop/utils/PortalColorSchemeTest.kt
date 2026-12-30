package com.prof18.feedflow.desktop.utils

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PortalColorSchemeTest {
    @Test
    fun `reads dark and light preferences`() {
        assertEquals(true, parsePortalDarkMode("(<uint32 1>,)"))
        assertEquals(false, parsePortalDarkMode("(<uint32 2>,)"))
    }

    @Test
    fun `gives no answer when there is no preference`() {
        assertNull(parsePortalDarkMode("(<uint32 0>,)"))
    }

    @Test
    fun `gives no answer when the reply is not usable`() {
        assertNull(parsePortalDarkMode(""))
        assertNull(parsePortalDarkMode("Error: The name is not activatable"))
    }
}

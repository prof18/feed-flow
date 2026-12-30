package com.prof18.feedflow.desktop.utils

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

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

    @Test
    fun `notices only color scheme changes`() {
        assertTrue(isColorSchemeChange(settingChanged("color-scheme")))
        assertFalse(isColorSchemeChange(settingChanged("contrast")))
        assertFalse(isColorSchemeChange("The name org.freedesktop.portal.Desktop is owned by :1.74"))
    }

    private fun settingChanged(key: String) =
        "/org/freedesktop/portal/desktop: org.freedesktop.portal.Settings.SettingChanged " +
            "('org.freedesktop.appearance', '$key', <uint32 1>)"
}

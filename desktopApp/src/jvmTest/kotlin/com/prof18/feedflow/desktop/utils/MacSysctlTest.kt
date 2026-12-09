package com.prof18.feedflow.desktop.utils

import com.prof18.feedflow.core.utils.DesktopOS
import com.prof18.feedflow.core.utils.getDesktopOS
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MacSysctlTest {

    @Test
    fun `readMacSysctlString returns the same model as the sysctl command`() {
        if (getDesktopOS() != DesktopOS.MAC) return
        val expected = ProcessBuilder("sysctl", "-n", "hw.model").start()
            .inputStream.bufferedReader().use { it.readLine().trim() }

        assertEquals(expected, readMacSysctlString("hw.model"))
    }

    @Test
    fun `readMacSysctlString returns the host name`() {
        if (getDesktopOS() != DesktopOS.MAC) return
        val expected = ProcessBuilder("uname", "-n").start()
            .inputStream.bufferedReader().use { it.readLine().trim() }

        assertEquals(expected, readMacSysctlString("kern.hostname"))
    }

    @Test
    fun `readMacSysctlString returns null for an unknown name`() {
        if (getDesktopOS() != DesktopOS.MAC) return

        assertNull(readMacSysctlString("feedflow.not.a.sysctl"))
    }
}

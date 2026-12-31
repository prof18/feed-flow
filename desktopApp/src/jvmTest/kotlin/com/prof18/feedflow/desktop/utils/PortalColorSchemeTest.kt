package com.prof18.feedflow.desktop.utils

import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import java.io.PipedInputStream
import java.io.PipedOutputStream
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

    @Test
    fun `follows a portal that starts after the app and later changes of the color scheme`() = runTest {
        val monitor = PipedOutputStream()
        val monitorOutput = PipedInputStream(monitor)
        var reply = "(<<uint32 1>>,)"

        watchPortalDarkMode { command, _ ->
            if (command == "monitor") monitorOutput else reply.byteInputStream()
        }.test {
            // Without closing it, a failed assertion would hang on the blocking read.
            monitor.use {
                monitor.print("The name org.freedesktop.portal.Desktop does not have an owner")
                monitor.print("The name org.freedesktop.portal.Desktop is owned by :1.74")
                assertEquals(true, awaitItem())

                reply = "(<<uint32 2>>,)"
                monitor.print(settingChanged("color-scheme"))
                assertEquals(false, awaitItem())

                monitor.print(settingChanged("contrast"))
            }
            awaitComplete()
        }
    }

    @Test
    fun `keeps the last preference when a later read fails`() = runTest {
        val monitorOutput =
            "The name org.freedesktop.portal.Desktop is owned by :1.74\n" + settingChanged("color-scheme")
        val replies = ArrayDeque(listOf("(<<uint32 1>>,)", ""))

        watchPortalDarkMode { command, _ ->
            (if (command == "monitor") monitorOutput else replies.removeFirst()).byteInputStream()
        }.test {
            assertEquals(true, awaitItem())
            awaitComplete()
        }
    }

    private fun PipedOutputStream.print(line: String) {
        write("$line\n".toByteArray())
        flush()
    }

    private fun settingChanged(key: String) =
        "/org/freedesktop/portal/desktop: org.freedesktop.portal.Settings.SettingChanged " +
            "('org.freedesktop.appearance', '$key', <uint32 1>)"
}

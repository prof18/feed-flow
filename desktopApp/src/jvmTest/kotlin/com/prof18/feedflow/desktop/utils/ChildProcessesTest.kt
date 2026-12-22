package com.prof18.feedflow.desktop.utils

import com.prof18.feedflow.core.utils.getDesktopOS
import com.prof18.feedflow.core.utils.isWindows
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertTrue

class ChildProcessesTest {
    private val processes = mutableListOf<Process>()

    @AfterTest
    fun tearDown() {
        processes.forEach { it.destroyForcibly() }
    }

    @Test
    fun `stops only the child processes running the given command`() {
        if (getDesktopOS().isWindows()) return
        val monitor = start("tail", "-f", "/dev/null")
        val other = start("cat")

        stopChildProcesses(command = "tail")

        assertTrue(monitor.waitFor(5, TimeUnit.SECONDS), "The matching child process is still running")
        assertTrue(other.isAlive, "An unrelated child process was stopped")
    }

    private fun start(vararg command: String): Process =
        ProcessBuilder(*command).start().also { processes += it }
}

package com.prof18.feedflow.desktop.utils

import com.prof18.feedflow.core.utils.DesktopOS
import com.prof18.feedflow.core.utils.getDesktopOS
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader

@Suppress("SwallowedException")
fun getUnixDeviceName(): String = try {
    val name = if (getDesktopOS() == DesktopOS.MAC) {
        readMacSysctlString("kern.hostname")
    } else {
        executeCommand(listOf("uname", "-n"))
    }
    name ?: "desktop"
} catch (e: IOException) {
    "desktop"
}

private fun executeCommand(command: List<String>): String? {
    val process = ProcessBuilder(command)
        .redirectErrorStream(true)
        .start()
    BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
        val output = reader.readLine()?.trim()
        process.waitFor()
        return output
    }
}

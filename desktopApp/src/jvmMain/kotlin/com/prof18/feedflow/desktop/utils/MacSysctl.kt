package com.prof18.feedflow.desktop.utils

import com.sun.jna.Memory
import com.sun.jna.platform.mac.SystemB
import com.sun.jna.platform.unix.LibCAPI.size_t

/**
 * Reads a string sysctl in-process. Spawning `sysctl` or `uname` instead goes through the JDK's
 * jspawnhelper, which the App Store sandbox kills at launch (issue #1762).
 */
internal fun readMacSysctlString(name: String): String? = runCatching {
    val size = size_t.ByReference()
    if (SystemB.INSTANCE.sysctlbyname(name, null, size, null, size_t()) != 0 || size.value.toLong() <= 0) {
        return null
    }
    val buffer = Memory(size.value.toLong())
    if (SystemB.INSTANCE.sysctlbyname(name, buffer, size, null, size_t()) != 0) return null
    buffer.getString(0).trim().takeIf { it.isNotEmpty() }
}.getOrNull()

package com.prof18.feedflow.shared.domain.recovery

// Ktor's JVM charsets are java.nio's, so there is nothing more the platform can decode.
internal actual fun decodeWithPlatformCharset(bytes: ByteArray, charsetName: String): String? = null

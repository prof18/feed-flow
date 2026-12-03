package com.prof18.feedflow.shared.domain.recovery

/**
 * Decodes [bytes] with a charset Ktor doesn't know on this platform, or returns null when the
 * platform doesn't know [charsetName] either.
 */
internal expect fun decodeWithPlatformCharset(bytes: ByteArray, charsetName: String): String?

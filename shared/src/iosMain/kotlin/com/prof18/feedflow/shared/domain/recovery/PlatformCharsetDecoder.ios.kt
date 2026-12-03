package com.prof18.feedflow.shared.domain.recovery

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringConvertEncodingToNSStringEncoding
import platform.CoreFoundation.CFStringConvertIANACharSetNameToEncoding
import platform.CoreFoundation.CFStringCreateWithCString
import platform.CoreFoundation.kCFStringEncodingInvalidId
import platform.CoreFoundation.kCFStringEncodingUTF8
import platform.Foundation.NSString
import platform.Foundation.create

@OptIn(ExperimentalForeignApi::class)
internal actual fun decodeWithPlatformCharset(bytes: ByteArray, charsetName: String): String? {
    val ianaName = CFStringCreateWithCString(null, charsetName, kCFStringEncodingUTF8) ?: return null
    val cfEncoding = try {
        CFStringConvertIANACharSetNameToEncoding(ianaName)
    } finally {
        CFRelease(ianaName)
    }
    if (cfEncoding == kCFStringEncodingInvalidId) return null
    if (bytes.isEmpty()) return ""
    val encoding = CFStringConvertEncodingToNSStringEncoding(cfEncoding)
    return bytes.usePinned { pinned ->
        NSString.create(bytes = pinned.addressOf(0), length = bytes.size.convert(), encoding = encoding)
    }?.toString()
}

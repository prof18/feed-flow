package com.prof18.feedflow.core.utils

/**
 * Where a localized [sentence] puts its only value, so the UI can style just that part.
 * Null when a translation lost the placeholder.
 */
fun valueStartIn(sentence: (String) -> String): Int? =
    sentence(MARKER).indexOf(MARKER).takeIf { it >= 0 }

private const val MARKER = "\uFFFC"

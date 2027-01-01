package com.prof18.feedflow.core.utils

actual suspend fun <T> withSuspensionGuard(reason: String, block: suspend () -> T): T = block()

actual suspend fun withExpiringSuspensionGuard(
    reason: String,
    block: suspend (isExpired: () -> Boolean) -> Unit,
) = block { false }

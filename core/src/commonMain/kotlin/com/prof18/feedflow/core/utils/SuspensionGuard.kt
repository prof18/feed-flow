package com.prof18.feedflow.core.utils

/**
 * Defers app suspension while [block] runs, so locks on the shared app-group container are
 * not held across a suspension. iOS kills a process that is suspended while holding a file
 * or SQLite lock on that container (0xdead10cc); the other platforms have no such constraint
 * and run [block] directly.
 *
 * Asserting background time is not free, so reserve this for work that scales with the amount
 * of synced data rather than applying it to every write.
 */
expect suspend fun <T> withSuspensionGuard(reason: String, block: suspend () -> T): T

/**
 * Like [withSuspensionGuard], for work split into short steps: check `isExpired` between steps and stop
 * once it is true, or at once if iOS grants no background time. The guard holds until [block] returns, so
 * the step in progress can finish; iOS kills an app that overstays by a few seconds.
 */
expect suspend fun withExpiringSuspensionGuard(
    reason: String,
    block: suspend (isExpired: () -> Boolean) -> Unit,
)

/** [withExpiringSuspensionGuard] as a dependency: iOS never grants the activity to a bare test process. */
fun interface ExpiringSuspensionGuard {
    suspend fun run(reason: String, block: suspend (isExpired: () -> Boolean) -> Unit)
}

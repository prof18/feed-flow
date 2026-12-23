package com.prof18.feedflow.core.utils

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update

/**
 * Stops the database's live queries while the iOS app is in the background.
 *
 * Every write wakes the queries observing the changed tables, and they re-run after the write's
 * [withSuspensionGuard] has already been released. A re-run that is still reading when iOS suspends
 * the app holds a lock on the app-group database, and the system kills the process (0xdead10cc).
 * While paused, the observers are unsubscribed so no query runs; resuming subscribes them again,
 * and each one emits the current data.
 *
 * The download of older articles also waits here, because iOS drops the requests of a suspended app.
 */
class LiveQueryGate {
    private val isOpen = MutableStateFlow(true)
    private val pauses = MutableStateFlow(0)

    val isPaused: Boolean get() = !isOpen.value

    /** Compare two readings to know whether the app was in the background in between. */
    val pauseCount: Int get() = pauses.value

    suspend fun awaitOpen() {
        isOpen.first { it }
    }

    fun pause() {
        pauses.update { it + 1 }
        isOpen.value = false
    }

    fun resume() {
        isOpen.value = true
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun <T> whileOpen(flow: Flow<T>): Flow<T> = isOpen.flatMapLatest { open -> if (open) flow else emptyFlow() }
}

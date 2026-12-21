package com.prof18.feedflow.shared.test

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Runnable
import kotlin.coroutines.CoroutineContext

/** Runs work at once, or keeps it queued while [hold] is true, so a test decides which query finishes first. */
class HoldableDispatcher : CoroutineDispatcher() {

    var hold: Boolean = false

    private val held = mutableListOf<Runnable>()

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        if (hold) {
            held.add(block)
        } else {
            block.run()
        }
    }

    fun release(index: Int = 0) {
        held.removeAt(index).run()
    }

    fun releaseAll() {
        hold = false
        while (held.isNotEmpty()) {
            release()
        }
    }

    /** The newest work finishes first, as when an old request is still waiting for a slow server. */
    fun releaseNewestFirst() {
        while (held.isNotEmpty()) {
            release(held.lastIndex)
        }
        hold = false
    }
}

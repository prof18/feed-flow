package com.prof18.feedflow.desktop.window

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MainWindowCloseSequenceTest {

    private val calls = mutableListOf<String>()

    @Test
    fun `the window state is saved before the backup, and the app exits last`() = runTest {
        sequence(backgroundScope).run()

        assertEquals(listOf("save", "prepare", "backup", "cleanup", "exit"), calls)
    }

    @Test
    fun `a second close request while the first one runs does nothing`() = runTest {
        val cleanupGate = CompletableDeferred<Unit>()
        val closeSequence = sequence(backgroundScope, cleanup = { cleanupGate.await() })

        val first = launch(start = CoroutineStart.UNDISPATCHED) { closeSequence.run() }
        closeSequence.run()
        runCurrent()
        cleanupGate.complete(Unit)
        first.join()

        assertEquals(listOf("save", "prepare", "backup", "cleanup", "exit"), calls)
    }

    @Test
    fun `the app still exits when the cleanup fails`() = runTest {
        val closeSequence = sequence(backgroundScope, cleanup = { error("close failed") })

        assertFailsWith<IllegalStateException> { closeSequence.run() }

        assertEquals(listOf("save", "prepare", "backup", "cleanup", "exit"), calls)
    }

    @Test
    fun `the app still exits when the close is cancelled`() = runTest {
        var backupEnded = false
        val closeSequence = sequence(backgroundScope, backup = { suspendForever { backupEnded = true } })

        val job = launch { closeSequence.run() }
        runCurrent()
        job.cancel()
        runCurrent()

        assertEquals(1, calls.count { it == "exit" })
        assertFalse("cleanup" in calls)
        assertTrue(backupEnded)
    }

    @Test
    fun `quit now stops waiting for the backup, skips the cleanup and exits`() = runTest {
        var backupEnded = false
        val closeSequence = sequence(backgroundScope, backup = { suspendForever { backupEnded = true } })

        launch { closeSequence.run() }
        runCurrent()
        assertFalse("exit" in calls)

        closeSequence.quitNow()
        runCurrent()

        assertEquals(1, calls.count { it == "exit" })
        assertFalse("cleanup" in calls)
        assertTrue(backupEnded)
    }

    @Test
    fun `quit now before the sequence starts skips the backup wait`() = runTest {
        val closeSequence = sequence(backgroundScope, backup = { suspendForever {} })

        closeSequence.quitNow()
        closeSequence.run()

        assertEquals(listOf("save", "prepare"), calls.take(2))
        assertEquals(1, calls.count { it == "exit" })
        assertFalse("cleanup" in calls)
    }

    private suspend fun suspendForever(onEnd: () -> Unit) {
        try {
            CompletableDeferred<Unit>().await()
        } finally {
            onEnd()
        }
    }

    private fun sequence(
        backupScope: CoroutineScope,
        backup: suspend () -> Unit = {},
        cleanup: suspend () -> Unit = {},
    ) = MainWindowCloseSequence(
        saveWindowState = { calls += "save" },
        prepareBackup = { calls += "prepare" },
        backup = {
            calls += "backup"
            backup()
        },
        cleanup = {
            calls += "cleanup"
            cleanup()
        },
        exit = { calls += "exit" },
        backupScope = backupScope,
    )
}

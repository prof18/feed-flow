package com.prof18.feedflow.desktop.window

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select

/**
 * Closes the main window in order: save its geometry while it is still showing, prepare the backup (show the
 * progress screen), run the backup in [backupScope], close the app's resources, then
 * exit. [quitNow] stops waiting for the backup: it is cancelled, the cleanup is skipped and the app exits.
 * Pending changes stay stored and upload at the next backup. Only the first close request runs the sequence;
 * later ones, such as a second click on the close button while the backup runs, do nothing. Exit runs even
 * when a step fails or the sequence is cancelled.
 */
internal class MainWindowCloseSequence(
    private val saveWindowState: suspend () -> Unit,
    private val prepareBackup: suspend () -> Unit,
    private val backup: suspend () -> Unit,
    private val cleanup: suspend () -> Unit,
    private val exit: () -> Unit,
    private val backupScope: CoroutineScope,
) {
    private var started = false
    private val skipBackup = CompletableDeferred<Unit>()

    fun quitNow() {
        skipBackup.complete(Unit)
    }

    /** Call it from the UI thread. */
    suspend fun run() {
        if (started) return
        started = true
        try {
            saveWindowState()
            prepareBackup()
            val backupJob = backupScope.launch { backup() }
            val backupFinished = try {
                select {
                    backupJob.onJoin { true }
                    skipBackup.onAwait { false }
                }
            } finally {
                backupJob.cancel()
            }
            if (backupFinished) cleanup()
        } finally {
            exit()
        }
    }
}

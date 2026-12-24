package com.bagelorb.dudepark.core.backup

import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Refreshes the backup copy a short while after the last parking mark or park pin edit, so edits made while not tracking aren't lost
 * with an uninstall. While tracking, the recorder's own backups cover them. A later edit restarts the wait, but never cancels a
 * backup that has started; [backUp] must not run two at once ([BackupRefresher] sees to that).
 */
class EditBackup(
    private val scope: CoroutineScope,
    private val delay: () -> Duration,
    private val isTracking: () -> Boolean,
    private val backUp: suspend () -> Unit,
) {
    private var pending: Job? = null

    @Synchronized
    fun onDataEdited() {
        pending?.cancel()
        pending = scope.launch {
            kotlinx.coroutines.delay(delay().toMillis())
            // In a job of its own, so that cancelling [pending] only ever cancels the wait.
            scope.launch { if (!isTracking()) backUp() }
        }
    }
}

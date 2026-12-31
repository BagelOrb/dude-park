package com.bagelorb.dudepark.core.backup

import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.consumeEach
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Has a small backup copy made a short while after something changed, also while tracking. What changes during that wait is in the same
 * copy, and a later change never puts it off. [backUp] returns false when it failed; it is tried again then, for as long as it takes, and
 * after another change as soon as after any.
 */
class ChangeBackup(
    scope: CoroutineScope,
    /** From the change to the copy. */
    private val wait: () -> Duration,
    private val retryAfter: () -> Duration,
    private val backUp: suspend () -> Boolean,
) {
    /** What comes in during a copy asks for one more. */
    private val changes = Channel<Unit>(Channel.CONFLATED)

    init {
        scope.launch {
            changes.consumeEach {
                delay(wait().toMillis())
                while (!backUp()) {
                    val changed = withTimeoutOrNull(retryAfter().toMillis()) { changes.receive() }
                    if (changed != null) delay(wait().toMillis())
                }
            }
        }
    }

    /** Something else than the location log or the activity estimates may have changed. Returns at once. */
    fun onChanged() {
        changes.trySend(Unit)
    }
}

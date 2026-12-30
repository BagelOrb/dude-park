package com.bagelorb.dudepark.core.exits

import java.time.Instant

/** Why Android says the app's process ended. */
enum class ExitReason {
    ERROR,
    NATIVE_ERROR,
    NOT_RESPONDING,
    LOW_MEMORY,
    TOO_MANY_RESOURCES,
    BY_USER,
    PERMISSION_CHANGE,
    UPDATED,
    SIGNAL,
    SELF,
    SYSTEM,
    UNKNOWN,
}

/**
 * One time that the app's process ended. [code] is the signal or exit status for [ExitReason.SIGNAL] and [ExitReason.SELF], else
 * Android's number of the reason. [description] is Android's own text, null without one.
 */
data class AppExit(val time: Instant, val reason: ExitReason, val code: Int, val description: String?)

/** Why the app stopped before, both lists with the newest first. [exits] is null where Android keeps no list (before Android 11). */
data class PastExits(val crashes: List<Crash>, val exits: List<AppExit>?)

interface ExitHistory {
    suspend fun read(): PastExits
}

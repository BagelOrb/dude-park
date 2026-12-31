package com.bagelorb.dudepark.core.pins

import java.time.Instant

/** What the [ParkPinKeeper] has to know, and to tell, about pins and a log that came from a backup. */
interface RestoredPins {
    /**
     * Up to when the pins are right although the log may miss why, as after restoring a backup without the log: no trip or missing trip
     * changes what they were by then. Null for never.
     */
    val knownUntil: Instant?

    /**
     * Runs the [look], which decides about pins from [since] on, while no backup is being restored, and takes in what it changed. The
     * look returns whether it took in something that the user said about the log: then what it changed is the user's doing.
     */
    suspend fun follow(since: Instant, look: suspend () -> Boolean)

    /** When nothing was ever restored. */
    object None : RestoredPins {
        override val knownUntil: Instant? = null

        override suspend fun follow(since: Instant, look: suspend () -> Boolean) {
            look()
        }
    }
}

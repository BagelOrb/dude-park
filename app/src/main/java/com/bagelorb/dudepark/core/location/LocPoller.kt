package com.bagelorb.dudepark.core.location

import com.bagelorb.dudepark.core.model.Loc
import kotlinx.coroutines.flow.Flow

/**
 * How to ask for locs: one every [intervalMillis], and up to one every [minIntervalMillis] if others make the phone find them anyway,
 * which costs nothing. Without [needsGps] Wi-Fi and cell towers will do. [isUrgent] asks for the first one now, not after an interval.
 */
data class Poll(
    val intervalMillis: Long,
    val minIntervalMillis: Long = intervalMillis,
    val needsGps: Boolean = true,
    val isUrgent: Boolean = true,
)

/** A stream of locs of which the caller says how much it may cost. */
interface LocPoller {
    /**
     * Locs as [poll] asks for them, for as long as it is collected. Fails as [LocationSource.locs] does. The first one can be a loc that
     * an earlier collection already gave.
     */
    fun locs(poll: Poll): Flow<Loc>
}

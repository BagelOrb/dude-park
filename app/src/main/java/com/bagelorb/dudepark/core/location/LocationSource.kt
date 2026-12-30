package com.bagelorb.dudepark.core.location

import com.bagelorb.dudepark.core.model.Loc
import kotlinx.coroutines.flow.Flow

/** Where positions come from. Adapters turn platform failures into [LocResult]s. */
interface LocationSource {
    /** The most recent position the platform already has, without starting a new search. */
    suspend fun lastKnownLoc(): Loc?

    /** Searches for a new loc; suspends until one arrives and is cancellable. */
    suspend fun currentLoc(): LocResult

    /**
     * A continuous stream of locs, about one per [intervalMillis], for as long as it is collected;
     * cancelling the collector stops the updates. Fails with [SecurityException] when fine location
     * isn't granted (also if revoked while collecting).
     *
     * A cancelled collector gets no more locs, so a source that then still has some gives them to [onCancelled], oldest first, before the
     * collection ends. The first ones can be locs that the collector already got: it can't say how far it came.
     */
    fun locs(intervalMillis: Long, onCancelled: suspend (List<Loc>) -> Unit = {}): Flow<Loc>
}

sealed interface LocResult {
    data class Received(val loc: Loc) : LocResult

    /** Fine location isn't granted; [approximateOnly] is true when only coarse location is. */
    data class PermissionMissing(val approximateOnly: Boolean) : LocResult

    data object GpsOff : LocResult

    /** The provider answered without a position. */
    data object NoLoc : LocResult
}

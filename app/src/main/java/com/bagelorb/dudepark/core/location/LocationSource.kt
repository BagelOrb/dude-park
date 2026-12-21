package com.bagelorb.dudepark.core.location

import com.bagelorb.dudepark.core.model.LocationFix
import kotlinx.coroutines.flow.Flow

/** Where positions come from. Adapters turn platform failures into [FixResult]s. */
interface LocationSource {
    /** The most recent position the platform already has, without starting a new search. */
    suspend fun lastKnownFix(): LocationFix?

    /** Searches for a new fix; suspends until one arrives and is cancellable. */
    suspend fun currentFix(): FixResult

    /**
     * A continuous stream of fixes, about one per [intervalMillis], for as long as it is collected;
     * cancelling the collector stops the updates. Fails with [SecurityException] when fine location
     * isn't granted (also if revoked while collecting).
     */
    fun fixes(intervalMillis: Long): Flow<LocationFix>
}

sealed interface FixResult {
    data class Fix(val fix: LocationFix) : FixResult

    /** Fine location isn't granted; [approximateOnly] is true when only coarse location is. */
    data class PermissionMissing(val approximateOnly: Boolean) : FixResult

    data object GpsOff : FixResult

    /** The provider answered without a position. */
    data object NoFix : FixResult
}

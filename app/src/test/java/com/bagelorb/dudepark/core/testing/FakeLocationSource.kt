package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.location.LocResult
import com.bagelorb.dudepark.core.location.LocationSource
import com.bagelorb.dudepark.core.model.Loc
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/**
 * Hand-written [LocationSource]. [currentLoc] answers at once with [autoResponse] when set;
 * otherwise it suspends (like a GPS still searching) until [respond] is called.
 */
class FakeLocationSource : LocationSource {
    var lastKnown: Loc? = null
    var autoResponse: LocResult? = null
    var currentLocCalls = 0
        private set

    private val stream = MutableSharedFlow<Loc>(extraBufferCapacity = 64)

    /** Intervals passed to [locs], in call order. */
    val requestedIntervals = mutableListOf<Long>()

    /** How many collectors of [locs] are currently active (0 once they are cancelled). */
    val activeLocCollectors: Int get() = stream.subscriptionCount.value

    private var pending: CompletableDeferred<LocResult>? = null

    override suspend fun lastKnownLoc(): Loc? = lastKnown

    override suspend fun currentLoc(): LocResult {
        currentLocCalls++
        autoResponse?.let { return it }
        val waiting = CompletableDeferred<LocResult>().also { pending = it }
        return waiting.await()
    }

    override fun locs(intervalMillis: Long, onCancelled: suspend (List<Loc>) -> Unit): Flow<Loc> {
        requestedIntervals += intervalMillis
        return stream
    }

    /** Delivers [loc] to everyone collecting [locs]. */
    suspend fun emitLoc(loc: Loc) = stream.emit(loc)

    fun respond(result: LocResult) {
        pending?.complete(result)
        pending = null
    }
}

fun aLoc(
    latitude: Double = 52.0,
    longitude: Double = 5.0,
    accuracyMeters: Float? = 4f,
    time: Instant = Instant.parse("2026-01-01T12:00:00Z"),
) = Loc(
    latitude = latitude,
    longitude = longitude,
    accuracyMeters = accuracyMeters,
    altitudeMeters = null,
    speedMetersPerSecond = null,
    bearingDegrees = null,
    time = time,
    provider = "gps",
    extra = null,
)

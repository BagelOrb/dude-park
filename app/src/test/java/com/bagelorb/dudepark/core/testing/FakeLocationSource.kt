package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.location.FixResult
import com.bagelorb.dudepark.core.location.LocationSource
import com.bagelorb.dudepark.core.model.LocationFix
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/**
 * Hand-written [LocationSource]. [currentFix] answers at once with [autoResponse] when set;
 * otherwise it suspends (like a GPS still searching) until [respond] is called.
 */
class FakeLocationSource : LocationSource {
    var lastKnown: LocationFix? = null
    var autoResponse: FixResult? = null
    var currentFixCalls = 0
        private set

    private val stream = MutableSharedFlow<LocationFix>(extraBufferCapacity = 64)

    /** Intervals passed to [fixes], in call order. */
    val requestedIntervals = mutableListOf<Long>()

    /** How many collectors of [fixes] are currently active (0 once they are cancelled). */
    val activeFixCollectors: Int get() = stream.subscriptionCount.value

    private var pending: CompletableDeferred<FixResult>? = null

    override suspend fun lastKnownFix(): LocationFix? = lastKnown

    override suspend fun currentFix(): FixResult {
        currentFixCalls++
        autoResponse?.let { return it }
        val waiting = CompletableDeferred<FixResult>().also { pending = it }
        return waiting.await()
    }

    override fun fixes(intervalMillis: Long): Flow<LocationFix> {
        requestedIntervals += intervalMillis
        return stream
    }

    /** Delivers [fix] to everyone collecting [fixes]. */
    suspend fun emitFix(fix: LocationFix) = stream.emit(fix)

    fun respond(result: FixResult) {
        pending?.complete(result)
        pending = null
    }
}

fun aFix(
    latitude: Double = 52.0,
    longitude: Double = 5.0,
    accuracyMeters: Float? = 4f,
    time: Instant = Instant.parse("2026-01-01T12:00:00Z"),
) = LocationFix(
    latitude = latitude,
    longitude = longitude,
    accuracyMeters = accuracyMeters,
    altitudeMeters = null,
    speedMetersPerSecond = null,
    bearingDegrees = null,
    time = time,
    provider = "gps",
)

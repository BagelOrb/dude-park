package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.location.FixResult
import com.bagelorb.dudepark.core.location.LocationSource
import com.bagelorb.dudepark.core.model.LocationFix
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred

/**
 * Hand-written [LocationSource]. [currentFix] answers at once with [autoResponse] when set;
 * otherwise it suspends (like a GPS still searching) until [respond] is called.
 */
class FakeLocationSource : LocationSource {
    var lastKnown: LocationFix? = null
    var autoResponse: FixResult? = null
    var currentFixCalls = 0
        private set

    private var pending: CompletableDeferred<FixResult>? = null

    override suspend fun lastKnownFix(): LocationFix? = lastKnown

    override suspend fun currentFix(): FixResult {
        currentFixCalls++
        autoResponse?.let { return it }
        val waiting = CompletableDeferred<FixResult>().also { pending = it }
        return waiting.await()
    }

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

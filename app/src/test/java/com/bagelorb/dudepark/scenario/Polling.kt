package com.bagelorb.dudepark.scenario

import com.bagelorb.dudepark.core.location.LocPoller
import com.bagelorb.dudepark.core.location.Poll
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeLocationSource
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import com.bagelorb.dudepark.feature.tracking.AdaptiveSource
import com.bagelorb.dudepark.feature.tracking.StillSkippingSource
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Random
import kotlin.math.cos
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

/** What a phone finds when it is asked for a loc in one of [seconds] seconds, with or without GPS; null when there is nothing to find. */
class Sky(val seconds: Int, val isIndoors: (second: Int) -> Boolean, val loc: (second: Int, needsGps: Boolean) -> Loc?)

/** One time that the phone looked for a loc: when, with GPS or not, and for how long that kept GPS on. */
class Ask(val second: Int, val usedGps: Boolean, val gpsSeconds: Int)

/** What recording left in the log, and what it asked of the phone for that. */
class Polled(val recording: Recording, val asks: List<Ask>, val hours: Double) {
    val cost get() = PollCost(asks.count { it.usedGps }, asks.count { !it.usedGps }, asks.sumOf { it.gpsSeconds }, recording.estimates.size, recording.locs.size, hours)
}

/** Counts that add up over runs. The seconds of GPS rest on [GPS_SECONDS] and [SEARCH_SECONDS], which are assumptions. */
data class PollCost(val gpsAsks: Int, val otherAsks: Int, val gpsSeconds: Int, val estimates: Int, val locs: Int, val hours: Double) {
    /** Each loc and each estimate wakes the app. */
    val wakeUps get() = gpsAsks + otherAsks + estimates

    /** An estimate, never a measurement: the costs that the app's own Battery use reckons with, a loc's going by the GPS time. */
    val milliampHours: Double get() {
        val settings = testSettingsRepository().settings.value
        return gpsSeconds / GPS_SECONDS.toDouble() * settings[SettingKeys.BATTERY_MAH_PER_LOC] + (otherAsks + estimates) * settings[SettingKeys.BATTERY_MAH_PER_ESTIMATE]
    }

    operator fun plus(other: PollCost) = PollCost(
        gpsAsks + other.gpsAsks, otherAsks + other.otherAsks, gpsSeconds + other.gpsSeconds, estimates + other.estimates, locs + other.locs, hours + other.hours,
    )
}

/** Mean time to a loc of a GPS that is asked every 30 s on the road (https://arxiv.org/abs/1409.2264). It also delays the loc here. */
const val GPS_SECONDS = 8

/** Indoors GPS mostly finds nothing before Play services gives up; how long that takes is a guess. */
const val SEARCH_SECONDS = 30

/**
 * Records what [sky] shows with the sources of the app: the plan decides, on what it got so far, when the phone is asked again. With
 * [isAdaptive] off it asks every minute unless the user is still, as the app did before (docs/specs/adaptive-sampling.md).
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun record(sky: Sky, estimates: List<ActivityEstimate>, start: Instant, isAdaptive: Boolean, overrides: Map<String, Any?> = emptyMap()): Polled {
    val asks = ArrayList<Ask>()
    val locs = ArrayList<Loc>()
    val received = estimates.filter { it.time < start.plusSeconds(sky.seconds.toLong()) }
    runTest {
        val seen = FakeActivityEstimateRepository()
        val steady = if (isAdaptive) emptyMap() else mapOf(SettingKeys.SPARSE_INTERVAL_SECONDS.name to 60)
        val settings = testSettingsRepository(overrides = overrides + steady)
        val poller = SkyPoller(sky, asks) { (currentTime / 1000).toInt() }
        val adaptive = AdaptiveSource(FakeLocationSource(), poller, seen, settings, MutableStateFlow(false))
        val source = StillSkippingSource(adaptive, seen, settings, clockFrom(start))
        val job = launch { source.locs(60_000, onCancelled = { locs += it }).collect { locs += it } }
        received.forEach {
            advanceTimeBy(Duration.between(start, it.time).toMillis() - currentTime)
            seen.save(it)
        }
        advanceTimeBy(sky.seconds * 1000L - currentTime)
        job.cancel()
    }
    return Polled(Recording(locs, received), asks, sky.seconds / 3600.0)
}

@OptIn(ExperimentalCoroutinesApi::class)
private fun TestScope.clockFrom(start: Instant) = object : Clock() {
    override fun instant(): Instant = start.plusMillis(testScheduler.currentTime)
    override fun getZone(): ZoneId = ZoneOffset.UTC
    override fun withZone(zone: ZoneId): Clock = this
}

private class SkyPoller(private val sky: Sky, private val asks: MutableList<Ask>, private val now: () -> Int) : LocPoller {
    override fun locs(poll: Poll): Flow<Loc> = flow {
        if (!poll.isUrgent) delay(poll.intervalMillis)
        while (true) {
            val second = now()
            if (second >= sky.seconds) return@flow
            val gpsSeconds = when {
                !poll.needsGps -> 0
                sky.isIndoors(second) -> SEARCH_SECONDS
                else -> GPS_SECONDS
            }
            asks += Ask(second, poll.needsGps, gpsSeconds)
            delay(GPS_SECONDS * 1000L)
            if (now() < sky.seconds) sky.loc(now(), poll.needsGps)?.let { emit(it) }
            delay(poll.intervalMillis - GPS_SECONDS * 1000L)
        }
    }
}

/** A recorded track as a [Sky]: whoever asks gets the next loc of it, if one comes within a minute. */
fun skyOf(track: List<Loc>, start: Instant, seed: Long): Sky {
    val seconds = IntArray(track.size) { Duration.between(start, track[it].time).seconds.toInt() }
    return Sky(seconds.last() + 1, isIndoors = { false }) { second, needsGps ->
        val next = seconds.binarySearch(second).let { if (it < 0) -it - 1 else it }
        val loc = track.getOrNull(next)?.takeIf { seconds[next] - second < ASK_SECONDS }
        if (needsGps) loc else loc?.let { withoutGps(it, Random(seed + second).also { random -> random.nextLong() }) }
    }
}

/** What Wi-Fi would make of [loc]: a guess. */
private fun withoutGps(loc: Loc, random: Random) = loc.copy(
    latitude = loc.latitude + random.nextGaussian() * WIFI_SIGMA_METERS / METERS_PER_DEGREE,
    longitude = loc.longitude + random.nextGaussian() * WIFI_SIGMA_METERS / METERS_PER_DEGREE / cos(Math.toRadians(loc.latitude)),
    accuracyMeters = 60f,
    speedMetersPerSecond = null,
    extra = null,
)

private const val ASK_SECONDS = 60
private const val WIFI_SIGMA_METERS = 40.0
private const val METERS_PER_DEGREE = 111_195.0

package com.bagelorb.dudepark.scenario

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.settings.Settings
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeParkPinRepository
import com.bagelorb.dudepark.core.testing.SimulatedLog
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.testParkPinKeeper
import com.bagelorb.dudepark.core.testing.testSettingsSpec
import com.bagelorb.dudepark.core.track.AnalysedTrack
import com.bagelorb.dudepark.core.track.TrackLog
import com.bagelorb.dudepark.core.track.analyseTrack
import com.bagelorb.dudepark.core.track.tuningOf
import com.bagelorb.dudepark.domain.classification.ActivityPeriod
import com.bagelorb.dudepark.domain.detection.distanceMeters
import java.time.Instant
import java.util.Locale

/** A stretch of the truth. */
typealias TruePeriod = ActivityPeriod

/** Runs a recording through the detection and classification of the app, with the settings it ships with. */
fun analyse(recording: Recording): AnalysedTrack =
    analyseTrack(TrackLog(null, TimeFilter.All, TimeWindow(null, null), recording.locs, recording.estimates), tuningOf(Settings.defaults(testSettingsSpec)))

/** How the found periods compare with the truth: the milliseconds that each true class was given each class. */
class Confusion(private val millis: Map<Pair<ActivityClass, ActivityClass>, Long>) {
    private val total = millis.values.sum()

    /** 0 to 100; null when nothing was tracked. */
    val rightPercent: Double? get() = if (total == 0L) null else 100.0 * millis.filterKeys { (truth, found) -> truth == found }.values.sum() / total

    /** The mistake that took most time, if any took a hundredth of it. */
    val worst: Pair<ActivityClass, ActivityClass>?
        get() = millis.filterKeys { (truth, found) -> truth != found }.maxByOrNull { it.value }?.takeIf { it.value * 100 >= total }?.key

    /** A line per true class: how much time it took, and the share of it that was given each class. */
    fun table(): String = ActivityClass.entries.joinToString("\n") { truth ->
        val given = ActivityClass.entries.associateWith { millis[truth to it] ?: 0L }
        val hours = given.values.sum() / 3_600_000.0
        String.format(Locale.ROOT, "%-8s %7.1f h: ", truth, hours) +
            given.entries.joinToString("  ") { (found, time) -> String.format(Locale.ROOT, "%s %.0f %%", found, time / 36_000.0 / maxOf(hours, 1e-9)) }
    }

    operator fun plus(other: Confusion) =
        Confusion((millis.keys + other.millis.keys).associateWith { (millis[it] ?: 0) + (other.millis[it] ?: 0) })
}

/** Compares the overlaps of [truth] and [found], both in time order; time that only one of them covers doesn't count. */
fun compare(truth: List<TruePeriod>, found: List<ActivityPeriod>): Confusion {
    val millis = HashMap<Pair<ActivityClass, ActivityClass>, Long>()
    var i = 0
    var j = 0
    while (i < truth.size && j < found.size) {
        val overlap = minOf(truth[i].endMillis, found[j].endMillis) - maxOf(truth[i].startMillis, found[j].startMillis)
        if (overlap > 0) millis.merge(truth[i].activityClass to found[j].activityClass, overlap, Long::plus)
        if (truth[i].endMillis <= found[j].endMillis) i++ else j++
    }
    return Confusion(millis)
}

/** The true periods of a day that began at [start]. */
fun TrueDay.periods(start: Instant): List<TruePeriod> {
    val periods = ArrayList<TruePeriod>()
    moments.forEachIndexed { second, moment ->
        val from = start.toEpochMilli() + second * 1000L
        val last = periods.lastOrNull()
        if (last?.activityClass == moment.activityClass) {
            periods[periods.lastIndex] = last.copy(endMillis = from + 1000)
        } else {
            periods += TruePeriod(from, from + 1000, moment.activityClass)
        }
    }
    return periods
}

/** The pins that are left when tracking stops at the end of [recording]. */
suspend fun pinsAfter(recording: Recording): List<ParkPin> {
    val locs = FakeLocRepository()
    val estimates = FakeActivityEstimateRepository()
    val pins = FakeParkPinRepository()
    recording.locs.forEach { locs.save(it) }
    recording.estimates.forEach { estimates.save(it) }
    testParkPinKeeper(locs, estimates, pins, clock = TestClock(recording.locs.last().time)).onTrackingStopped()
    return pins.parked
}

/** Whether one of these pins of [transport] lies within [meters] of [spot]. */
fun List<ParkPin>.hasNear(transport: Transport, spot: Spot, meters: Double = 150.0): Boolean = any {
    it.transport == transport &&
        distanceMeters(it.latitude, it.longitude, SimulatedLog.latitudeOf(spot.north), SimulatedLog.longitudeOf(spot.east)) <= meters
}

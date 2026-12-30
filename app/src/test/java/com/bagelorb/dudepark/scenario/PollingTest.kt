package com.bagelorb.dudepark.scenario

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeParkPinRepository
import com.bagelorb.dudepark.core.testing.SimulatedLog
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testParkPinKeeper
import com.bagelorb.dudepark.domain.detection.distanceMeters
import java.io.File
import java.time.Duration
import java.time.Instant
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

/**
 * What adaptive sampling saves on the made-up days, and what it does to the parkings: the same days, met by the same phone, once asked
 * for a loc every minute and once as the app does now. Each day with four kinds of Google, as that decides a lot. The tables go to
 * `build/scenarios/polling.md`; docs/design/battery.md keeps them.
 */
@Category(TestKind.Simulation::class)
class PollingTest {
    @Test
    fun askingLessOftenCostsNoParkings() {
        val before = runs(isAdaptive = false)
        val phones = Network.entries.associateWith { runs(isAdaptive = true, network = it) }
        val text = table(before, phones)
        println(text)
        File("build/scenarios").apply { mkdirs() }.resolve("polling.md").writeText(text)

        val failures = phones.flatMap { (network, after) ->
            val (cost, oldCost) = costOf(after) to costOf(before)
            val (asks, seconds) = MOST.getValue(network)
            val isCostly = cost.gpsAsks > asks * oldCost.gpsAsks || cost.gpsSeconds > seconds * oldCost.gpsSeconds
            (worse(Quality(before), Quality(after)) + listOfNotNull("$cost, was $oldCost".takeIf { isCostly })).map { "$network: $it" }
        }
        assertEquals(text, emptyList<String>(), failures)
    }

    private fun worse(old: Quality, new: Quality) = listOfNotNull(
        "found ${new.found} of ${new.all}, was ${old.found}".takeIf { new.found < old.found - old.all * PERCENT },
        "${new.extra} extra pins, was ${old.extra}".takeIf { new.extra > old.extra + old.all * PERCENT },
        "${new.meters} m off, was ${old.meters}".takeIf { new.meters > old.meters + 2 },
        "${new.minutes} min late, was ${old.minutes}".takeIf { new.minutes > old.minutes + 0.5 },
        "right ${new.right}, was ${old.right}".takeIf { new.right < old.right - 1 },
    )

    /** Why real tracks can stand in for asking a phone: with the same errors, the loc that a track has a little later does as well. */
    @Test
    fun aTrackThatIsThinnedGivesTheSameParkingsAsAPhoneThatIsAsked() {
        val direct = runs(isAdaptive = true, googles = listOf(Google.VAGUE))
        val thinned = runs(isAdaptive = true, googles = listOf(Google.VAGUE), secondsPerTrackLoc = 5)

        val (asked, track) = Quality(direct) to Quality(thinned)
        assertEquals(asked.found.toDouble(), track.found.toDouble(), 2 * asked.all * PERCENT)
        assertEquals(asked.meters, track.meters, 5.0)
    }

    private class Found(val meters: Double, val minutes: Double)

    private class Run(val scenario: String, val google: Google, val cost: PollCost, val classes: List<ClassCost>, val found: List<Found?>, val extra: Int, val right: Double)

    private class ClassCost(val activityClass: ActivityClass, val hours: Double, val gpsAsks: Int, val otherAsks: Int)

    private class Quality(runs: List<Run>) {
        private val parkings = runs.flatMap { it.found }
        val all = parkings.size
        val found = parkings.count { it != null }
        val extra = runs.sumOf { it.extra }
        val meters = parkings.filterNotNull().map { it.meters }.average()
        val minutes = parkings.filterNotNull().map { it.minutes }.average()
        val right = runs.map { it.right }.average()
    }

    private fun costOf(runs: List<Run>) = runs.map { it.cost }.reduce { a, b -> a + b }

    private fun runs(isAdaptive: Boolean, googles: List<Google> = GOOGLES, network: Network = Network.WIFI, secondsPerTrackLoc: Int? = null): List<Run> {
        val jobs = SCENARIOS.flatMap { scenario -> googles.flatMap { google -> SEEDS.map { Triple(scenario, google, it * 1000L) } } }
        return jobs.inParallel { (scenario, google, seed) -> run(scenario, scenario.phone.with(google, network), google, seed, isAdaptive, secondsPerTrackLoc) }
    }

    private fun run(scenario: Scenario, phone: Phone, google: Google, seed: Long, isAdaptive: Boolean, secondsPerTrackLoc: Int?): Run {
        val day = TrueDay(seed).apply(scenario.day)
        val sky = phone.sky(day, START, seed + 1).let { sky ->
            if (secondsPerTrackLoc == null) sky else skyOf((0 until sky.seconds step secondsPerTrackLoc).mapNotNull { sky.loc(it, true) }, START, seed)
        }
        val polled = record(sky, phone.estimates(day, START, seed + 2), START, isAdaptive)
        val pins = runBlocking { look(polled.recording, until = null) }
        val unclaimed = pins.toMutableList()
        val found = day.parkings.map { parking ->
            unclaimed.filter { it.isOf(parking) }.minByOrNull { it.metersTo(parking) }?.let {
                unclaimed -= it
                Found(it.metersTo(parking), minutesUntilFound(polled.recording, parking))
            }
        }
        val classes = day.moments.groupingBy { it.activityClass }.eachCount().map { (activityClass, seconds) ->
            val (gps, other) = polled.asks.filter { day.moments[it.second].activityClass == activityClass }.partition { it.usedGps }
            ClassCost(activityClass, seconds / 3600.0, gps.size, other.size)
        }
        val right = compare(day.periods(START), analyse(polled.recording).periods).rightPercent ?: 0.0
        return Run(scenario.name, google, polled.cost, classes, found, unclaimed.size, right)
    }

    /** The app looks for pins when a loc comes in, so until the first loc after which there is one. */
    private fun minutesUntilFound(recording: Recording, parking: TrueParking): Double {
        val parked = START.plusSeconds(parking.second.toLong())
        val looks = recording.locs.map { it.time }.filter { it > parked } + recording.locs.last().time
        val first = looks.firstOrNull { until -> runBlocking { look(recording, until) }.any { it.isOf(parking) } } ?: looks.last()
        return Duration.between(parked, first).seconds / 60.0
    }

    private fun ParkPin.isOf(parking: TrueParking) = transport == parking.transport && metersTo(parking) <= FOUND_METERS &&
        abs(Duration.between(START, Instant.ofEpochMilli(timeMillis)).seconds - parking.second) < FOUND_SECONDS

    private fun ParkPin.metersTo(parking: TrueParking) =
        distanceMeters(latitude, longitude, SimulatedLog.latitudeOf(parking.spot.north), SimulatedLog.longitudeOf(parking.spot.east))

    /** The pins there are, or that a trip took again: at the end of the recording, or at a look [until] then while it goes on. */
    private suspend fun look(recording: Recording, until: Instant?): List<ParkPin> {
        checkNotInPool()
        val locs = FakeLocRepository()
        val estimates = FakeActivityEstimateRepository()
        val pins = FakeParkPinRepository()
        recording.locs.filter { until == null || it.time <= until }.forEach { locs.save(it) }
        recording.estimates.filter { until == null || it.time <= until }.forEach { estimates.save(it) }
        val keeper = testParkPinKeeper(locs, estimates, pins, clock = TestClock(until ?: recording.locs.last().time))
        if (until == null) keeper.onTrackingStopped() else keeper.lookSoon()
        return pins.stored
    }

    private fun table(before: List<Run>, phones: Map<Network, List<Run>>) = buildString {
        val after = phones.getValue(Network.WIFI)
        fun row(name: String, vararg cells: Any) = appendLine("| $name | " + cells.joinToString(" | ") { if (it is Double) String.format(Locale.ROOT, "%.1f", it) else "$it" } + " |")
        val both = listOf("before" to before, "after" to after)
        appendLine("| Per hour | GPS asked | Asked without GPS | GPS on, s (est.) | Wake-ups | Locs | mAh (est.) |\n|---|--:|--:|--:|--:|--:|--:|")
        val groups = GOOGLES.map { google -> "Google $google" to { run: Run -> run.google == google } } + ("all" to { _: Run -> true })
        for ((name, isIn) in groups) {
            for ((time, runs) in both) {
                val cost = costOf(runs.filter(isIn))
                row("$name, $time", cost.gpsAsks / cost.hours, cost.otherAsks / cost.hours, cost.gpsSeconds / cost.hours, cost.wakeUps / cost.hours, cost.locs / cost.hours, cost.milliampHours / cost.hours)
            }
        }
        appendLine("\n| Without GPS the phone finds | GPS asked per hour | GPS on, s per hour (est.) | mAh per hour (est.) | Found | Extra pins | Metres off | Minutes until found |\n|---|--:|--:|--:|--:|--:|--:|--:|")
        for ((name, runs) in listOf("every minute (before)" to before) + phones.map { (network, runs) -> network.name.lowercase().replace('_', ' ') to runs }) {
            val (cost, quality) = costOf(runs) to Quality(runs)
            row(name, cost.gpsAsks / cost.hours, cost.gpsSeconds / cost.hours, cost.milliampHours / cost.hours, "${quality.found} of ${quality.all}", quality.extra, quality.meters, quality.minutes)
        }
        appendLine("\n| GPS asked per hour of | before | after | after, without GPS |\n|---|--:|--:|--:|")
        for (activityClass in ActivityClass.entries) {
            val (old, new) = listOf(before, after).map { runs -> runs.flatMap { it.classes }.filter { it.activityClass == activityClass } }
            val hours = old.sumOf { it.hours }
            row(activityClass.name.lowercase().replace('_', ' '), old.sumOf { it.gpsAsks } / hours, new.sumOf { it.gpsAsks } / hours, new.sumOf { it.otherAsks } / hours)
        }
        appendLine("\n| Parkings | Found | Missed | Extra pins | Metres off | Minutes until found | Right class, % |\n|---|--:|--:|--:|--:|--:|--:|")
        val days = groups + SCENARIOS.map { it.name }.filter { name -> before.any { it.scenario == name && (it.found.isNotEmpty() || it.extra > 0) } }.map { name -> name to { run: Run -> run.scenario == name } }
        for ((name, isIn) in days) {
            for ((time, runs) in both) {
                val quality = Quality(runs.filter(isIn))
                row("$name, $time", "${quality.found} of ${quality.all}", quality.all - quality.found, quality.extra, quality.meters, quality.minutes, quality.right)
            }
        }
    }

    private companion object {
        val START: Instant = Instant.parse("2026-03-02T07:00:00Z")
        val SEEDS = 1..20
        val GOOGLES = listOf(Google.RIGHT, Google.VAGUE, Google.LATE, Google.SILENT)
        const val PERCENT = 0.01

        /** The most GPS locs asked for and time of GPS, as a share of what asking every minute takes. */
        val MOST = mapOf(Network.WIFI to (0.7 to 0.65), Network.CELL_TOWERS to (0.8 to 0.75), Network.NONE to (0.8 to 0.75))
        const val FOUND_METERS = 150.0
        const val FOUND_SECONDS = 900
    }
}

package com.bagelorb.dudepark.scenario

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.domain.detection.distanceMeters
import java.io.File
import java.time.Instant
import java.util.Locale
import java.util.stream.Collectors
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.experimental.categories.Category

/**
 * Real tracks of people who noted how they travelled, with Google's estimates made up, since the tracks have none. Runs only where
 * scripts/geolife.py put the tracks: they may not be in the repo. Nothing that this prints or fails with may hold a loc.
 */
@Category(TestKind.Simulation::class)
class RealTracksTest {
    @Test
    fun realTracksAreAsRightAsTheyWere() {
        val files = File(FOLDER).listFiles { file -> file.extension == "json" }.orEmpty().sortedBy { it.name }
        assumeTrue("No real tracks", files.isNotEmpty())
        val text = StringBuilder()
        val tooLow = LEAST.flatMap { (seconds, least) ->
            score(files.parallelStream().map { scored(it, seconds) }.collect(Collectors.toList()), seconds, least, text)
        }
        println(text)
        File(FOLDER, "scores.md").writeText(text.toString())
        assertEquals("Worse than before; see the table above", emptyList<String>(), tooLow)
    }

    /** Adds the table of [days] to [text], and gives what is below its minimum. */
    private fun score(days: List<Day>, seconds: Int, least: Map<String, Pair<Int, Int>>, text: StringBuilder): List<String> {
        val scores = days.flatMap { it.legs }.groupBy({ it.by }, { it }).map { (by, legs) ->
            Score(by, legs.map { it.vague }.reduce { a, b -> a + b }, legs.map { it.silent }.reduce { a, b -> a + b })
        }.sortedByDescending { it.vague.hours }
        val pins = days.flatMap { it.pins }.groupBy({ it.first }, { it.second })
        val covered = scores.map { it.vague }.reduce { a, b -> a + b }.coveredPercent
        text.appendLine(table(days.size, seconds, covered, scores, pins))
        writeReport(File(FOLDER, "report-$seconds.html"), "Real tracks, a loc every $seconds s", days.map { it.item }.sortedBy { compare(it.track.truth, it.found).rightPercent ?: 0.0 }.take(REPORTED))

        val found = scores.associateBy { it.by }
        return least.filter { (by, least) ->
            val score = found[by]
            score == null || score.vague.isBelow(least.first) || score.silent.isBelow(least.second)
        }.keys.map { "$it, $seconds s" } + LEAST_PINS.filter { (transport, least) -> pins[transport].orEmpty().count { it } < least }.keys.map { "$it pins, $seconds s" }
    }

    /** Too little time right, or too little of it given a class at all. */
    private fun Confusion.isBelow(leastRight: Int) = (rightPercent ?: 0.0) < leastRight || coveredPercent < LEAST_COVERED

    /**
     * Asking less often, as the app does, mustn't cost parkings on these tracks either, compared with asking every minute. A track holds
     * what a GPS found that was always on, so this doesn't show what it costs a GPS to begin again (docs/specs/adaptive-sampling.md).
     */
    @Test
    fun askingLessOftenCostsNoParkings() {
        val files = File(FOLDER).listFiles { file -> file.extension == "json" }.orEmpty().sortedBy { it.name }
        assumeTrue("No real tracks", files.isNotEmpty())
        val text = StringBuilder("### The same days, asked every minute or adaptively\n\n")
        text.appendLine("| Google | Sampling | GPS asked per hour | GPS on, s per hour (est.) | Cars found | Bicycles found | Pins | Right |\n|---|---|--:|--:|--:|--:|--:|--:|")
        val lost = listOf(Google.VAGUE, Google.SILENT).flatMap { google ->
            val (before, after) = listOf(false, true).map { isAdaptive ->
                files.parallelStream().map { asked(it, google, isAdaptive) }.collect(Collectors.toList()).also { text.appendLine(row(google, isAdaptive, it)) }
            }
            Transport.entries.filter { transport -> after.found(transport) < before.found(transport) - SPARE_PINS }.map { "$it with Google $google" }
        }
        println(text)
        File(FOLDER, "polling.md").writeText(text.toString())
        assertEquals("Fewer parkings than when asked every minute; see the table above", emptyList<String>(), lost)
    }

    private class Asked(val cost: PollCost, val parkings: List<Pair<Transport, Boolean>>, val pins: Int, val right: Confusion)

    private fun List<Asked>.found(transport: Transport) = sumOf { day -> day.parkings.count { it == transport to true } }

    private fun row(google: Google, isAdaptive: Boolean, days: List<Asked>): String {
        val cost = days.map { it.cost }.reduce { a, b -> a + b }
        val found = Transport.entries.associateWith { transport -> "${days.found(transport)} of ${days.sumOf { day -> day.parkings.count { it.first == transport } }}" }
        return String.format(
            Locale.ROOT, "| %s | %s | %.1f | %.0f | %s | %s | %d | %.1f %% |", google.name.lowercase(), if (isAdaptive) "adaptive" else "every minute",
            cost.gpsAsks / cost.hours, cost.gpsSeconds / cost.hours, found[Transport.VEHICLE], found[Transport.BICYCLE],
            days.sumOf { it.pins }, days.map { it.right }.reduce { a, b -> a + b }.rightPercent,
        )
    }

    private fun asked(file: File, google: Google, isAdaptive: Boolean): Asked {
        val real = readTrueRecording(file.readText())
        val start = real.recording.locs.first().time
        val seed = file.nameWithoutExtension.hashCode().toLong()
        val sky = skyOf(real.recording.locs, start, seed)
        val polled = record(sky, estimatesOf(real.truth, google, start, sky.seconds, seed), start, isAdaptive)
        val pins = runBlocking { pinsAfter(polled.recording) }
        return Asked(polled.cost, parkingsOf(real, pins), pins.size, compare(real.truth, analyse(polled.recording).periods))
    }

    private class Leg(val by: String, val vague: Confusion, val silent: Confusion)

    private class Score(val by: String, val vague: Confusion, val silent: Confusion)

    /** [pins] says of each tracked car or bicycle that was left behind whether a pin stands there. */
    private class Day(val item: ReportItem, val legs: List<Leg>, val pins: List<Pair<Transport, Boolean>>)

    private fun scored(file: File, secondsPerLoc: Int): Day {
        val read = readTrueRecording(file.readText())
        val silent = TrueRecording(Recording(thinned(read.recording.locs, secondsPerLoc), emptyList()), read.truth, read.by)
        val locs = silent.recording.locs
        val start = locs.first().time
        val seconds = (locs.last().time.epochSecond - start.epochSecond).toInt()
        val estimates = estimatesOf(silent.truth, Google.VAGUE, start, seconds, file.nameWithoutExtension.hashCode().toLong())
        val vague = TrueRecording(Recording(locs, estimates), silent.truth, silent.by)
        val foundVague = analyse(vague.recording).periods
        val foundSilent = analyse(silent.recording).periods
        val legs = silent.truth.zip(silent.by) { period, by -> Leg(by, compare(listOf(period), foundVague), compare(listOf(period), foundSilent)) }
        return Day(ReportItem(file.nameWithoutExtension, "", vague, foundVague), legs, pinsOf(vague))
    }

    private fun estimatesOf(truth: List<TruePeriod>, google: Google, start: Instant, seconds: Int, seed: Long) = google.estimates(start, seconds, seed) { second ->
        val millis = start.toEpochMilli() + second * 1000L
        truth.find { millis in it.startMillis..<it.endMillis }?.activityClass
    }

    /** The locs of [locs] at least so many [seconds] apart. */
    private fun thinned(locs: List<Loc>, seconds: Int): List<Loc> {
        val kept = ArrayList<Loc>()
        locs.forEach { if (kept.isEmpty() || it.time.epochSecond - kept.last().time.epochSecond >= seconds) kept += it }
        return kept
    }

    /** The last car and bicycle of the day, if their driver walked on from there. */
    private fun pinsOf(track: TrueRecording) = parkingsOf(track, runBlocking { pinsAfter(track.recording) })

    private fun parkingsOf(track: TrueRecording, pins: List<ParkPin>): List<Pair<Transport, Boolean>> = OWN.mapNotNull { (by, transport) ->
        val i = track.by.lastIndexOf(by)
        val end = track.truth.getOrNull(i)?.endMillis
        val next = track.truth.getOrNull(i + 1)
        if (end == null || next == null || !next.isWalkFrom(end)) return@mapNotNull null
        val spot = track.recording.locs.minBy { abs(it.time.toEpochMilli() - end) }
        transport to pins.any { it.transport == transport && distanceMeters(it.latitude, it.longitude, spot.latitude, spot.longitude) <= PIN_METERS }
    }

    private fun TruePeriod.isWalkFrom(end: Long) =
        activityClass == ActivityClass.ON_FOOT && startMillis - end < WALK_MILLIS && endMillis - startMillis > WALK_MILLIS

    private fun table(days: Int, seconds: Int, covered: Double, scores: List<Score>, pins: Map<Transport, List<Boolean>>): String = buildString {
        appendLine("### $days real days, a loc every $seconds s, by how people really travelled\n")
        appendLine("| Really | Hours | Right | Right without Google | Most often taken for |\n|---|--:|--:|--:|---|")
        scores.forEach {
            val mistake = it.vague.worst?.second?.name?.lowercase()?.replace('_', ' ') ?: "–"
            appendLine(String.format(Locale.ROOT, "| %s | %.1f | %.1f %% | %.1f %% | %s |", it.by, it.vague.hours, it.vague.rightPercent, it.silent.rightPercent, mistake))
        }
        appendLine()
        pins.toSortedMap().forEach { (transport, found) ->
            appendLine("- ${transport.name.lowercase()} left behind: a pin within ${PIN_METERS.toInt()} m for ${found.count { it }} of ${found.size}")
        }
        appendLine(String.format(Locale.ROOT, "- time that got a class at all: %.1f %%", covered))
        appendLine("\n*Right* is the share of the time that got a class. Google's estimates are made up: right 40 % of the time, else no idea.")
    }

    private companion object {
        const val FOLDER = "build/real-tracks"

        /** How many days the report shows, the worst first. */
        const val REPORTED = 60
        const val PIN_METERS = 150.0
        const val WALK_MILLIS = 180_000L
        val OWN = mapOf("car" to Transport.VEHICLE, "bike" to Transport.BICYCLE)

        /**
         * Per time between two locs (the app records one a minute, or more often) the least percentage right, with and without Google; a
         * way of travelling with hardly any time has none. As in [Least].
         */
        val LEAST = mapOf(
            20 to mapOf(
                "walk" to (78 to 60),
                "bus" to (77 to 25),
                "car" to (90 to 70),
                "bike" to (85 to 70),
                "train" to (94 to 92),
                "subway" to (71 to 63),
                "taxi" to (83 to 61),
                "airplane" to (90 to 86),
            ),
            60 to mapOf(
                "walk" to (79 to 62),
                "bus" to (64 to 24),
                "car" to (87 to 68),
                "bike" to (83 to 68),
                "train" to (95 to 93),
                "subway" to (71 to 63),
                "taxi" to (78 to 57),
                "airplane" to (89 to 84),
            ),
        )

        /** Of each way of travelling, with and without Google. */
        const val LEAST_COVERED = 96
        /** There are few parkings in the tracks, and another second to ask at can turn one. */
        const val SPARE_PINS = 1
        val LEAST_PINS = mapOf(Transport.VEHICLE to 12, Transport.BICYCLE to 9)
    }
}

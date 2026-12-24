package com.bagelorb.dudepark.scenario

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.domain.detection.distanceMeters
import java.io.File
import java.util.Locale
import java.util.stream.Collectors
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Real tracks of people who noted how they travelled, with Google's estimates made up, since the tracks have none. Runs only where
 * scripts/geolife.py put the tracks: they may not be in the repo. Nothing that this prints or fails with may hold a loc.
 */
class RealTracksTest {
    @Test
    fun realTracksAreAsRightAsTheyWere() {
        val files = File(FOLDER).listFiles { file -> file.extension == "json" }.orEmpty().sortedBy { it.name }
        assumeTrue("No real tracks", files.isNotEmpty())
        val days = files.parallelStream().map(::scored).collect(Collectors.toList())

        val scores = days.flatMap { it.legs }.groupBy({ it.by }, { it }).map { (by, legs) ->
            Score(by, legs.map { it.vague }.reduce { a, b -> a + b }, legs.map { it.silent }.reduce { a, b -> a + b })
        }.sortedByDescending { it.vague.hours }
        val pins = days.flatMap { it.pins }.groupBy({ it.first }, { it.second })
        val covered = scores.map { it.vague }.reduce { a, b -> a + b }.coveredPercent
        val table = table(days.size, covered, scores, pins)
        println(table)
        File(FOLDER, "scores.md").writeText(table)
        writeReport(File(FOLDER, "report.html"), "Real tracks", days.map { it.item }.sortedBy { compare(it.track.truth, it.found).rightPercent ?: 0.0 }.take(REPORTED))

        val found = scores.associateBy { it.by }
        val tooLow = LEAST.filter { (by, least) ->
            val score = found[by]
            score == null || score.vague.isBelow(least.first) || score.silent.isBelow(least.second)
        }.keys + LEAST_PINS.filter { (transport, least) -> pins[transport].orEmpty().count { it } < least }.keys
        assertEquals("Worse than before; see the table above", emptySet<Any>(), tooLow)
    }

    /** Too little time right, or too little of it given a class at all. */
    private fun Confusion.isBelow(leastRight: Int) = (rightPercent ?: 0.0) < leastRight || coveredPercent < LEAST_COVERED

    private class Leg(val by: String, val vague: Confusion, val silent: Confusion)

    private class Score(val by: String, val vague: Confusion, val silent: Confusion)

    /** [pins] says of each own car or bicycle that was left behind whether a pin stands there. */
    private class Day(val item: ReportItem, val legs: List<Leg>, val pins: List<Pair<Transport, Boolean>>)

    private fun scored(file: File): Day {
        val silent = readTrueRecording(file.readText())
        val locs = silent.recording.locs
        val start = locs.first().time
        val seconds = (locs.last().time.epochSecond - start.epochSecond).toInt()
        val estimates = Google.VAGUE.estimates(start, seconds, file.nameWithoutExtension.hashCode().toLong()) { second ->
            val millis = start.toEpochMilli() + second * 1000L
            silent.truth.find { millis in it.startMillis..<it.endMillis }?.activityClass
        }
        val vague = TrueRecording(Recording(locs, estimates), silent.truth, silent.by)
        val foundVague = analyse(vague.recording).periods
        val foundSilent = analyse(silent.recording).periods
        val legs = silent.truth.zip(silent.by) { period, by -> Leg(by, compare(listOf(period), foundVague), compare(listOf(period), foundSilent)) }
        return Day(ReportItem(file.nameWithoutExtension, "", vague, foundVague), legs, pinsOf(vague))
    }

    /** The last car and bicycle of the day, if their driver walked on from there. */
    private fun pinsOf(track: TrueRecording): List<Pair<Transport, Boolean>> {
        val pins = runBlocking { pinsAfter(track.recording) }
        return OWN.mapNotNull { (by, transport) ->
            val i = track.by.lastIndexOf(by)
            val end = track.truth.getOrNull(i)?.endMillis
            val next = track.truth.getOrNull(i + 1)
            if (end == null || next == null || !next.isWalkFrom(end)) return@mapNotNull null
            val spot = track.recording.locs.minBy { abs(it.time.toEpochMilli() - end) }
            transport to pins.any { it.transport == transport && distanceMeters(it.latitude, it.longitude, spot.latitude, spot.longitude) <= PIN_METERS }
        }
    }

    private fun TruePeriod.isWalkFrom(end: Long) =
        activityClass == ActivityClass.ON_FOOT && startMillis - end < WALK_MILLIS && endMillis - startMillis > WALK_MILLIS

    private fun table(days: Int, covered: Double, scores: List<Score>, pins: Map<Transport, List<Boolean>>): String = buildString {
        appendLine("### $days real days, by how people really travelled\n")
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

        /** The least percentage right, with and without Google; a way of travelling with hardly any time has none. As in [Least]. */
        val LEAST = mapOf(
            "walk" to (86 to 60),
            "bus" to (82 to 31),
            "car" to (92 to 74),
            "bike" to (87 to 71),
            "train" to (95 to 92),
            "subway" to (73 to 62),
            "taxi" to (86 to 63),
            "airplane" to (89 to 84),
        )
        /** Of each way of travelling, with and without Google. */
        const val LEAST_COVERED = 98
        val LEAST_PINS = mapOf(Transport.VEHICLE to 12, Transport.BICYCLE to 9)
    }
}

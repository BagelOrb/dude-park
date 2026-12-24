package com.bagelorb.dudepark.scenario

import java.io.File
import java.time.Instant
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test

/** The files to look at: every scenario as an export the app opens, and reports of the made-up days and of real tracks. */
class ScenarioFilesTest {
    @Test
    fun everyScenarioIsAFileThatReadsBackTheSame() = runTest {
        val folder = File("build/scenarios").apply { mkdirs() }
        val items = SCENARIOS.map { scenario ->
            val day = TrueDay(SEED).apply(scenario.day)
            val made = TrueRecording(scenario.phone.record(day, START, SEED + 1), day.periods(START))
            val file = File(folder, "${scenario.name}.json").apply { writeText(exportText(made)) }

            val read = readTrueRecording(file.readText())

            assertEquals(scenario.name, made.recording.locs, read.recording.locs)
            assertEquals(scenario.name, made.recording.estimates, read.recording.estimates)
            assertEquals(scenario.name, made.truth, read.truth)
            ReportItem(scenario.name, scenario.about, read, analyse(read.recording).periods)
        }
        writeReport(File(folder, "report.html"), "Made-up days", items)
    }

    /** Only where `app/build/real-tracks` holds files; the tracks themselves may not be in the repo. */
    @Test
    fun realTracksAreScored() {
        val files = File("build/real-tracks").listFiles { file -> file.extension == "json" }.orEmpty().sortedBy { it.name }
        assumeTrue("No real tracks", files.isNotEmpty())
        val items = files.toList().parallelStream().map { file ->
            val track = readTrueRecording(file.readText())
            ReportItem(file.nameWithoutExtension, "", track, analyse(track.recording).periods)
        }.toList()

        val all = items.map { compare(it.track.truth, it.found) }.reduce { a, b -> a + b }

        println("${items.size} real tracks\n${all.table()}")
        writeReport(File("build/real-tracks/report.html"), "Real tracks", items.sortedBy { compare(it.track.truth, it.found).rightPercent ?: 0.0 }.take(REPORTED))
    }

    private companion object {
        const val SEED = 1000L

        /** How many real tracks the report shows, the worst first. */
        const val REPORTED = 60
        val START: Instant = Instant.parse("2026-03-02T07:00:00Z")
    }
}

package com.bagelorb.dudepark.scenario

import com.bagelorb.dudepark.core.testing.TestKind
import java.io.File
import java.time.Instant
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

/** The files to look at: every scenario as an export the app opens, and a report of them all. */
@Category(TestKind.Simulation::class)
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

    private companion object {
        const val SEED = 1000L
        val START: Instant = Instant.parse("2026-03-02T07:00:00Z")
    }
}

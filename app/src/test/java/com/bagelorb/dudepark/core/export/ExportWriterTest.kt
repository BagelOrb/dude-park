package com.bagelorb.dudepark.core.export

import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.core.model.LocationFix
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeLabelRepository
import com.bagelorb.dudepark.core.testing.FakeLocationFixRepository
import com.bagelorb.dudepark.core.testing.FakeParkingMarkRepository
import com.bagelorb.dudepark.core.testing.anExportHeader
import com.bagelorb.dudepark.core.testing.exportTestSettings
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class ExportWriterTest {
    private val fixes = FakeLocationFixRepository()
    private val estimates = FakeActivityEstimateRepository()
    private val labels = FakeLabelRepository()
    private val marks = FakeParkingMarkRepository()

    private suspend fun write(
        header: ExportHeader = anExportHeader(),
        lookback: Duration = Duration.ZERO,
    ): String = StringBuilder().also { ExportWriter(fixes, estimates, labels, marks).write(it, header, exportTestSettings(), lookback) }.toString()

    private fun fix(time: String, lat: Double = 52.0, lon: Double = 5.0, accuracy: Float? = null, provider: String = "gps") = LocationFix(
        latitude = lat, longitude = lon, accuracyMeters = accuracy, altitudeMeters = null, speedMetersPerSecond = null,
        bearingDegrees = null, time = Instant.parse(time), provider = provider,
    )

    @Test
    fun theOutputMatchesTheCommittedFormatVersion2GoldenFileByteForByte() = runTest {
        fixes.save(
            LocationFix(
                latitude = 52.2297001, longitude = 21.0122002, accuracyMeters = 12.0f, altitudeMeters = 110.5,
                speedMetersPerSecond = 1.25f, bearingDegrees = 270.0f, time = Instant.parse("2026-03-29T00:59:59.999Z"), provider = "fused",
            ),
        )
        fixes.save(fix("2026-03-29T01:00:00Z"))
        fixes.save(fix("2026-03-29T10:15:00.007Z", lat = -33.8688, lon = 151.2093, accuracy = 3.5f))
        estimates.save(ActivityEstimate(Instant.parse("2026-03-29T00:59:01Z"), mapOf(ActivityType.IN_VEHICLE to 0, ActivityType.STILL to 100)))
        estimates.save(
            ActivityEstimate(
                Instant.parse("2026-03-29T01:00:01Z"),
                ActivityType.entries.zip(listOf(10, 5, 20, 15, 5, 40, 3, 2)).toMap(),
            ),
        )

        val instant = Instant::parse
        labels.add(label(1, "2026-03-28T22:00:00Z", "2026-03-29T00:30:00Z", LabelClass.VEHICLE, null, "2026-03-28T22:00:00Z", "2026-03-28T22:00:00Z")) // starts before the range: clipped
        labels.add(label(2, "2026-03-29T00:30:00Z", "2026-03-29T01:30:00Z", LabelClass.ON_FOOT, "to \"work\"", "2026-03-29T00:00:00Z", "2026-03-29T00:10:00Z"))
        labels.add(label(3, "2026-03-29T23:00:00Z", "2026-03-30T00:00:00Z", LabelClass.STILL, null, "2026-03-29T00:00:00Z", "2026-03-29T00:00:00Z")) // starts at the range's end: not in it
        marks.addMark(ParkingMark(1, instant("2026-03-29T01:00:00Z").toEpochMilli(), 52.0, 5.0, "garage", instant("2026-03-29T01:05:00Z").toEpochMilli()))
        marks.addMark(ParkingMark(2, instant("2026-03-29T23:00:00Z").toEpochMilli(), 52.0, 5.0, null, 0)) // at the range's end: not in it

        val golden = checkNotNull(javaClass.getResourceAsStream("/export/golden-v2.json")).use { it.readBytes() }

        assertArrayEquals(golden, write().toByteArray(Charsets.UTF_8))
    }

    private fun label(id: Long, start: String, end: String, labelClass: LabelClass, note: String?, created: String, updated: String) =
        Label(id, Instant.parse(start).toEpochMilli(), Instant.parse(end).toEpochMilli(), labelClass, note, Instant.parse(created).toEpochMilli(), Instant.parse(updated).toEpochMilli())

    @Test
    fun thePositionReadingsAreWrittenUnderTheKeyFixes() = runTest {
        fixes.save(fix("2026-03-29T01:00:00Z"))

        assertEquals(true, write().contains("\n  \"fixes\": [\n    {\"t\": \"2026-03-29T03:00:00.000+02:00\", \"lat\": 52.0, \"lon\": 5.0, \"prov\": \"gps\"}\n  ],"))
    }

    @Test
    fun anEmptyRangeWritesEmptyArraysOnTheirOwnLine() = runTest {
        val text = write()

        assertEquals(true, text.contains("  \"fixes\": [],\n  \"activityEstimates\": [],\n  \"labels\": [],\n  \"parkingMarks\": []\n}\n"))
    }

    @Test
    fun anOpenRangeWritesNullBounds() = runTest {
        val text = write(anExportHeader(range = ExportRange(null, null, "all")))

        assertEquals(true, text.contains("  \"range\": {\"from\": null, \"to\": null, \"choice\": \"all\"},\n"))
    }

    @Test
    fun onlyFixesInsideTheRangeAreWritten() = runTest {
        fixes.save(fix("2026-03-28T22:59:59.999Z")) // just before from
        fixes.save(fix("2026-03-28T23:00:00Z")) // from is included
        fixes.save(fix("2026-03-29T23:00:00Z")) // to is excluded

        assertEquals(1, write().lines().count { it.startsWith("    {\"t\": ") })
    }

    @Test
    fun estimatesStartOneLookbackBeforeTheRangeSoTheFirstFixStillFindsItsEstimate() = runTest {
        estimates.save(ActivityEstimate(Instant.parse("2026-03-28T22:58:00Z"), mapOf(ActivityType.STILL to 90))) // 2 min before from
        estimates.save(ActivityEstimate(Instant.parse("2026-03-28T22:50:00Z"), mapOf(ActivityType.STILL to 80))) // 10 min before from

        val text = write(lookback = Duration.ofMinutes(5))

        assertEquals(true, text.contains("\"t\": \"2026-03-28T23:58:00.000+01:00\", \"still\": 90"))
        assertEquals(false, text.contains("\"still\": 80"))
    }

    @Test
    fun theProviderIsEscaped() = runTest {
        fixes.save(fix("2026-03-29T01:00:00Z", provider = "a\"b\\c"))

        assertEquals(true, write().contains("\"prov\": \"a\\\"b\\\\c\"}"))
    }

    @Test
    fun anEstimateWithNothingReportedIsOnlyATime() = runTest {
        estimates.save(ActivityEstimate(Instant.parse("2026-03-29T01:00:01Z"), emptyMap()))

        assertEquals(true, write().contains("    {\"t\": \"2026-03-29T03:00:01.000+02:00\"}\n"))
    }

    @Test
    fun theOffsetFollowsTheZoneAtEachInstantAcrossTheDstChange() = runTest {
        fixes.save(fix("2026-03-29T00:59:59.999Z")) // one millisecond before the clocks jump
        fixes.save(fix("2026-03-29T01:00:00Z")) // after

        val times = write().lines().filter { it.startsWith("    {\"t\": ") }.map { it.substringAfter("\"t\": \"").substringBefore("\"") }

        assertEquals(listOf("2026-03-29T01:59:59.999+01:00", "2026-03-29T03:00:00.000+02:00"), times)
    }

    @Test
    fun aLabelRunningPastTheRangesEndIsClippedToIt() = runTest {
        // The range ends at 2026-03-29T23:00Z, which is 2026-03-30T01:00 in Amsterdam.
        labels.add(label(1, "2026-03-29T22:00:00Z", "2026-03-30T02:00:00Z", LabelClass.STILL, null, "2026-03-29T00:00:00Z", "2026-03-29T00:00:00Z"))

        val line = write().lines().single { "\"class\"" in it }

        assertEquals(true, line.contains("\"end\": \"2026-03-30T01:00:00.000+02:00\""))
    }
}

package com.bagelorb.dudepark.core.export

import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.LocExtra
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeClassCorrectionRepository
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeParkingMarkRepository
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.anExportHeader
import com.bagelorb.dudepark.core.testing.exportTestSettings
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class ExportWriterTest {
    private val locs = FakeLocRepository()
    private val estimates = FakeActivityEstimateRepository()
    private val marks = FakeParkingMarkRepository()

    private suspend fun write(
        header: ExportHeader = anExportHeader(),
        lookback: Duration = Duration.ZERO,
    ): String = StringBuilder().also { ExportWriter(locs, estimates, marks, FakeClassCorrectionRepository()).write(it, header, exportTestSettings(), lookback) }.toString()

    private fun loc(time: String, lat: Double = 52.0, lon: Double = 5.0, accuracy: Float? = null, provider: String = "gps") = Loc(
        latitude = lat, longitude = lon, accuracyMeters = accuracy, altitudeMeters = null, speedMetersPerSecond = null,
        bearingDegrees = null, time = Instant.parse(time), provider = provider, extra = null,
    )

    @Test
    fun theOutputMatchesTheCommittedFormatVersion2GoldenFileByteForByte() = runTest {
        locs.save(
            Loc(
                latitude = 52.2297001, longitude = 21.0122002, accuracyMeters = 12.0f, altitudeMeters = 110.5,
                speedMetersPerSecond = 1.25f, bearingDegrees = 270.0f, time = Instant.parse("2026-03-29T00:59:59.999Z"), provider = "fused",
                extra = null,
            ),
        )
        locs.save(loc("2026-03-29T01:00:00Z"))
        locs.save(loc("2026-03-29T10:15:00.007Z", lat = -33.8688, lon = 151.2093, accuracy = 3.5f))
        estimates.save(ActivityEstimate(Instant.parse("2026-03-29T00:59:01Z"), mapOf(ActivityType.IN_VEHICLE to 0, ActivityType.STILL to 100)))
        estimates.save(
            ActivityEstimate(
                Instant.parse("2026-03-29T01:00:01Z"),
                ActivityType.entries.zip(listOf(10, 5, 20, 15, 5, 40, 3, 2)).toMap(),
            ),
        )

        val instant = Instant::parse
        marks.addMark(ParkingMark(1, instant("2026-03-29T01:00:00Z").toEpochMilli(), 52.0, 5.0, "garage", instant("2026-03-29T01:05:00Z").toEpochMilli()))
        marks.addMark(ParkingMark(2, instant("2026-03-29T23:00:00Z").toEpochMilli(), 52.0, 5.0, null, 0)) // at the range's end: not in it

        val golden = checkNotNull(javaClass.getResourceAsStream("/export/golden-v2.json")).use { it.readBytes() }

        assertArrayEquals(golden, write().toByteArray(Charsets.UTF_8))
    }

    @Test
    fun thePositionReadingsAreWrittenUnderTheKeyFixes() = runTest {
        locs.save(loc("2026-03-29T01:00:00Z"))

        assertEquals(true, write().contains("\n  \"fixes\": [\n    {\"t\": \"2026-03-29T03:00:00.000+02:00\", \"lat\": 52.0, \"lon\": 5.0, \"prov\": \"gps\"}\n  ],"))
    }

    @Test
    fun theSpeedAccuracyOfALocIsWrittenUnderItsOwnKey() = runTest {
        locs.save(loc("2026-03-29T01:00:00Z").copy(speedMetersPerSecond = 1.5f, extra = LocExtra(0.5f)))

        assertTrue(write(), write().contains(""""spd": 1.5, "speedAccuracy": 0.5, "prov": "gps"}"""))
    }

    @Test
    fun anEmptyRangeWritesEmptyArraysOnTheirOwnLine() = runTest {
        val text = write()

        assertEquals(true, text.contains("  \"fixes\": [],\n  \"activityEstimates\": [],\n  \"parkingMarks\": []\n}\n"))
    }

    @Test
    fun anOpenRangeWritesNullBounds() = runTest {
        val text = write(anExportHeader(range = ExportRange(null, null, "all")))

        assertEquals(true, text.contains("  \"range\": {\"from\": null, \"to\": null, \"choice\": \"all\"},\n"))
    }

    @Test
    fun onlyLocsInsideTheRangeAreWritten() = runTest {
        locs.save(loc("2026-03-28T22:59:59.999Z")) // just before from
        locs.save(loc("2026-03-28T23:00:00Z")) // from is included
        locs.save(loc("2026-03-29T23:00:00Z")) // to is excluded

        assertEquals(1, write().lines().count { it.startsWith("    {\"t\": ") })
    }

    @Test
    fun estimatesStartOneLookbackBeforeTheRangeSoTheFirstLocStillFindsItsEstimate() = runTest {
        estimates.save(ActivityEstimate(Instant.parse("2026-03-28T22:58:00Z"), mapOf(ActivityType.STILL to 90))) // 2 min before from
        estimates.save(ActivityEstimate(Instant.parse("2026-03-28T22:50:00Z"), mapOf(ActivityType.STILL to 80))) // 10 min before from

        val text = write(lookback = Duration.ofMinutes(5))

        assertEquals(true, text.contains("\"t\": \"2026-03-28T23:58:00.000+01:00\", \"still\": 90"))
        assertEquals(false, text.contains("\"still\": 80"))
    }

    @Test
    fun theProviderIsEscaped() = runTest {
        locs.save(loc("2026-03-29T01:00:00Z", provider = "a\"b\\c"))

        assertEquals(true, write().contains("\"prov\": \"a\\\"b\\\\c\"}"))
    }

    @Test
    fun anEstimateWithNothingReportedIsOnlyATime() = runTest {
        estimates.save(ActivityEstimate(Instant.parse("2026-03-29T01:00:01Z"), emptyMap()))

        assertEquals(true, write().contains("    {\"t\": \"2026-03-29T03:00:01.000+02:00\"}\n"))
    }

    @Test
    fun theOffsetFollowsTheZoneAtEachInstantAcrossTheDstChange() = runTest {
        locs.save(loc("2026-03-29T00:59:59.999Z")) // one millisecond before the clocks jump
        locs.save(loc("2026-03-29T01:00:00Z")) // after

        val times = write().lines().filter { it.startsWith("    {\"t\": ") }.map { it.substringAfter("\"t\": \"").substringBefore("\"") }

        assertEquals(listOf("2026-03-29T01:59:59.999+01:00", "2026-03-29T03:00:00.000+02:00"), times)
    }
}

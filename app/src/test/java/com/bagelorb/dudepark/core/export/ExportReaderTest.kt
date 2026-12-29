package com.bagelorb.dudepark.core.export

import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.LocExtra
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeClassCorrectionRepository
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeParkingMarkRepository
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.anExportHeader
import com.bagelorb.dudepark.core.testing.exportTestSettings
import com.bagelorb.dudepark.core.testing.exportTestSpec
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class ExportReaderTest {
    private val logged = mutableListOf<String>()
    private val reader = ExportReader(exportTestSpec) { logged += it }

    private fun loc(time: String, accuracy: Float? = 5f, altitude: Double? = null, speed: Float? = null, bearing: Float? = null) = Loc(
        latitude = 52.2297001, longitude = 21.0122002, accuracyMeters = accuracy, altitudeMeters = altitude,
        speedMetersPerSecond = speed, bearingDegrees = bearing, time = Instant.parse(time), provider = "fused", extra = null,
    )

    private suspend fun export(
        locs: List<Loc>,
        estimates: List<ActivityEstimate> = emptyList(),
        marks: List<ParkingMark> = emptyList(),
        header: ExportHeader = anExportHeader(range = ExportRange(null, null, "all")),
    ): String {
        val locLog = FakeLocRepository().also { log -> locs.forEach { log.save(it) } }
        val estimateLog = FakeActivityEstimateRepository().also { log -> estimates.forEach { log.save(it) } }
        val markLog = FakeParkingMarkRepository().also { log -> marks.forEach { log.addMark(it) } }
        return StringBuilder().also { ExportWriter(locLog, estimateLog, markLog, FakeClassCorrectionRepository()).write(it, header, exportTestSettings(), Duration.ZERO) }.toString()
    }

    private fun ok(text: String): ExportFile = (reader.read(text) as ExportReadResult.Ok).file

    @Test
    fun locsWithAllFieldsSurviveTheRoundTripExactly() = runTest {
        val locs = listOf(loc("2026-12-21T17:28:32.120Z", accuracy = 12.3f, altitude = 110.5, speed = 1.1f, bearing = 359.9f))

        assertEquals(locs, ok(export(locs)).locs)
    }

    @Test
    fun locsWithoutAccuracyOrOtherOptionalFieldsComeBackWithNulls() = runTest {
        val locs = listOf(loc("2026-12-21T17:28:32Z", accuracy = null))

        assertEquals(locs, ok(export(locs)).locs)
    }

    @Test
    fun theSpeedAccuracySurvivesTheRoundTrip() = runTest {
        val locs = listOf(loc("2026-12-21T17:28:32Z").copy(extra = LocExtra(0.37f)), loc("2026-12-21T17:29:32Z"))

        assertEquals(locs, ok(export(locs)).locs)
    }

    private suspend fun readWithSpeedAccuracy(value: String): ExportReadResult =
        reader.read(export(listOf(loc("2026-12-21T17:28:32Z"))).replace("\"prov\"", "\"speedAccuracy\": $value, \"prov\""))

    @Test
    fun anUnusableSpeedAccuracyIsAbsentAndTheFileIsStillRead() = runTest {
        val values = listOf("null", "\"0.5\"", "-1.0", "true", "false", "NaN", "abc", "1e99", "{}", "{\"a\": 1}", "[]", "[0.5]")

        for (value in values) {
            val result = readWithSpeedAccuracy(value)

            assertTrue("$value: $result", result is ExportReadResult.Ok)
            assertNull(value, (result as ExportReadResult.Ok).file.locs.single().extra)
        }
    }

    @Test
    fun estimatesSurviveTheRoundTripIncludingTheTypesThatWereNotReported() = runTest {
        val estimates = listOf(
            ActivityEstimate(Instant.parse("2026-12-21T17:28:01Z"), mapOf(ActivityType.IN_VEHICLE to 0, ActivityType.STILL to 100)),
            ActivityEstimate(Instant.parse("2026-12-21T17:29:01Z"), emptyMap()),
            ActivityEstimate(Instant.parse("2026-12-21T17:30:01Z"), ActivityType.entries.associateWith { it.ordinal * 7 }),
        )

        assertEquals(estimates, ok(export(emptyList(), estimates)).estimates)
    }

    @Test
    fun anEmptyRangeComesBackAsEmptyLists() = runTest {
        val file = ok(export(emptyList()))

        assertEquals(emptyList<Loc>(), file.locs)
        assertEquals(emptyList<ActivityEstimate>(), file.estimates)
    }

    @Test
    fun instantsAroundTheDstChangeComeBackExactly() = runTest {
        val locs = listOf(loc("2026-03-29T00:59:59.999Z"), loc("2026-03-29T01:00:00.000Z"), loc("2026-10-25T00:59:59.999Z"), loc("2026-10-25T01:00:00.000Z"))

        assertEquals(locs.map { it.time }, ok(export(locs)).locs.map { it.time })
    }

    @Test
    fun theHeaderComesBackWithTheRangeAndTheZone() = runTest {
        val header = anExportHeader(zone = ZoneId.of("Asia/Kolkata"))

        assertEquals(header, ok(export(emptyList(), header = header)).header)
    }

    @Test
    fun theSettingsComeBackWithAllKeysIncludingMapKeys() = runTest {
        assertEquals(exportTestSettings(), ok(export(emptyList())).settings)
    }

    @Test
    fun theCommittedFormatVersion1FileIsRead() {
        val text = checkNotNull(javaClass.getResourceAsStream("/export/golden-v1.json")).use { it.readBytes().toString(Charsets.UTF_8) }

        val file = ok(text)

        assertEquals(3, file.locs.size)
        assertEquals(Instant.parse("2026-03-29T00:59:59.999Z"), file.locs[0].time)
        assertEquals(listOf(10, 5, 20, 15, 5, 40, 3, 2), file.estimates[1].confidences.values.toList())
        assertEquals("SM-S731B", file.header.device.model)
    }

    @Test
    fun aVersion2ExportListsItsPositionReadingsUnderTheKeyFixes() {
        val text = """{"format": "dudepark-export", "formatVersion": 2, "exportedAt": "2026-12-21T18:30:00+01:00", "timeZone": "UTC",
            "fixes": [{"t": "2026-03-29T01:00:00.007Z", "lat": 52.5, "lon": 5.25, "acc": 3.5, "alt": 110.5, "spd": 1.25, "brg": 270.0, "prov": "fused"}]}"""

        assertEquals(
            listOf(Loc(52.5, 5.25, 3.5f, 110.5, 1.25f, 270.0f, Instant.parse("2026-03-29T01:00:00.007Z"), "fused", extra = null)),
            ok(text).locs,
        )
    }

    @Test
    fun aVersion1FileHasNoParkingMarks() {
        val text = checkNotNull(javaClass.getResourceAsStream("/export/golden-v1.json")).use { it.readBytes().toString(Charsets.UTF_8) }

        val file = ok(text)

        assertEquals(emptyList<ParkingMark>(), file.parkingMarks)
    }

    @Test
    fun theCommittedFormatVersion2FileIsRead() {
        val text = checkNotNull(javaClass.getResourceAsStream("/export/golden-v2.json")).use { it.readBytes().toString(Charsets.UTF_8) }

        val file = ok(text)

        assertEquals(3, file.locs.size)
        assertEquals(
            listOf(ParkingMark(0, Instant.parse("2026-03-29T01:00:00Z").toEpochMilli(), 52.0, 5.0, "garage", Instant.parse("2026-03-29T01:05:00Z").toEpochMilli())),
            file.parkingMarks,
        )
    }

    @Test
    fun parkingMarksSurviveTheRoundTrip() = runTest {
        val marks = listOf(ParkingMark(1, 1_767_225_700_000, 52.1234567, 4.7654321, "level 2", 1_767_225_800_000, 12.3f))

        val file = ok(export(emptyList(), marks = marks))

        assertEquals(marks.map { it.copy(id = 0) }, file.parkingMarks)
    }

    /** Files from before the labels went still open: the key is ignored, whatever it holds. */
    @Test
    fun theLabelsOfAnOlderFileAreIgnored() {
        val old = checkNotNull(javaClass.getResourceAsStream("/export/golden-v2-with-labels.json")).use { it.readBytes().toString(Charsets.UTF_8) }
        val current = checkNotNull(javaClass.getResourceAsStream("/export/golden-v2.json")).use { it.readBytes().toString(Charsets.UTF_8) }

        val file = ok(old.replace("\"VEHICLE\"", "\"HOVERCRAFT\""))

        assertEquals(ok(current).locs, file.locs)
        assertEquals(ok(current).parkingMarks, file.parkingMarks)
        assertEquals(1, file.parkingMarks.size)
    }

    @Test
    fun aFileOfAnotherFormatIsNotAnExport() {
        assertEquals(ExportReadResult.NotAnExport, reader.read("""{"format": "something-else", "formatVersion": 1, "fixes": []}"""))
    }

    @Test
    fun aFileWithoutAFormatIsNotAnExport() {
        assertEquals(ExportReadResult.NotAnExport, reader.read("""{"version": 1, "values": {}}"""))
    }

    @Test
    fun aNewerFormatVersionIsRefusedWithBothVersions() {
        assertEquals(
            ExportReadResult.TooNew(fileVersion = 3, supportedVersion = 2),
            reader.read("""{"format": "dudepark-export", "formatVersion": 3, "fixes": []}"""),
        )
    }

    @Test
    fun aNewerFormatVersionIsRefusedBeforeTheRestIsLookedAt() {
        assertEquals(
            ExportReadResult.TooNew(fileVersion = 7, supportedVersion = 2),
            reader.read("""{"format": "dudepark-export", "formatVersion": 7, "fixes": "now an object"}"""),
        )
    }

    @Test
    fun textThatIsNotJsonIsInvalid() {
        assertTrue(reader.read("this is not json {") is ExportReadResult.Invalid)
    }

    @Test
    fun anEmptyFileIsInvalid() {
        assertTrue(reader.read("") is ExportReadResult.Invalid)
    }

    @Test
    fun aJsonArrayIsInvalid() {
        assertTrue(reader.read("[1, 2, 3]") is ExportReadResult.Invalid)
    }

    @Test
    fun aFileCutOffInTheMiddleIsInvalid() = runTest {
        val text = export(listOf(loc("2026-12-21T17:28:32Z")))

        assertTrue(reader.read(text.take(text.length / 2)) is ExportReadResult.Invalid)
    }

    @Test
    fun aLocWithoutALatitudeIsInvalidAndNamesTheRecord() = runTest {
        val text = export(listOf(loc("2026-12-21T17:28:32Z"), loc("2026-12-21T17:29:32Z"))).replace("\"lat\": 52.2297001, ", "")

        val result = reader.read(text) as ExportReadResult.Invalid

        assertTrue(result.detail, result.detail.contains("fixes[0]"))
    }

    @Test
    fun aLocWithAnUnreadableTimeIsInvalid() = runTest {
        val text = export(listOf(loc("2026-12-21T17:28:32Z"))).replace("2026-12-21T18:28:32.000+01:00", "yesterday")

        assertTrue(reader.read(text) is ExportReadResult.Invalid)
    }

    @Test
    fun aFileWithoutTheFixesListIsInvalid() {
        assertTrue(reader.read("""{"format": "dudepark-export", "formatVersion": 1, "exportedAt": "2026-12-21T18:30:00+01:00", "timeZone": "UTC"}""") is ExportReadResult.Invalid)
    }

    @Test
    fun settingsThatCannotBeUsedAreNullAndTheFileIsStillRead() = runTest {
        val text = export(listOf(loc("2026-12-21T17:28:32Z"))).replace("\"settings\": {\"version\": 1,", "\"settings\": {\"version\": 0,")

        val file = ok(text)

        assertNull(file.settings)
        assertEquals(1, file.locs.size)
    }

    @Test
    fun aValueOutsideItsRangeInTheSettingsIsIgnored() = runTest {
        val text = export(emptyList()).replace("\"tracking.fixIntervalSeconds\": 30", "\"tracking.fixIntervalSeconds\": 1")

        assertEquals(60, ok(text).settings?.get(SettingKeys.LOC_INTERVAL_SECONDS))
        assertTrue(logged.any { it.contains("tracking.fixIntervalSeconds") })
    }

    @Test
    fun aTimeTooFarAwayToStoreIsInvalidNotACrash() {
        val text = """{"format":"dudepark-export","formatVersion":1,"exportedAt":"2026-12-21T17:00:00Z","timeZone":"UTC","fixes":[],
            "parkingMarks":[{"t":"+999999999-01-01T00:00:00Z","lat":1.0,"lon":2.0}]}"""

        assertTrue(reader.read(text) is ExportReadResult.Invalid)
    }

    @Test
    fun aClassCorrectionOfAnUnknownClassMakesTheFileInvalid() = runTest {
        val record = """{"from": "2026-03-29T03:00:00.000+02:00", "to": "2026-03-29T03:10:00.000+02:00", "class": "flying"}"""
        val text = StringBuilder().also {
            ExportWriter(FakeLocRepository(), FakeActivityEstimateRepository(), FakeParkingMarkRepository(), FakeClassCorrectionRepository())
                .write(it, anExportHeader(), exportTestSettings(), Duration.ZERO)
        }.toString().replace("\"parkingMarks\": []", "\"classCorrections\": [$record]")

        val result = ExportReader(exportTestSettings().spec) { }.read(text)

        assertEquals(ExportReadResult.Invalid("classCorrections[0] has no valid \"class\""), result)
    }
}

package com.bagelorb.dudepark.core.export

import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeLabelRepository
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeParkingMarkRepository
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

class ExportReaderTest {
    private val logged = mutableListOf<String>()
    private val reader = ExportReader(exportTestSpec) { logged += it }

    private fun loc(time: String, accuracy: Float? = 5f, altitude: Double? = null, speed: Float? = null, bearing: Float? = null) = Loc(
        latitude = 52.2297001, longitude = 21.0122002, accuracyMeters = accuracy, altitudeMeters = altitude,
        speedMetersPerSecond = speed, bearingDegrees = bearing, time = Instant.parse(time), provider = "fused",
    )

    private suspend fun export(
        locs: List<Loc>,
        estimates: List<ActivityEstimate> = emptyList(),
        labels: List<Label> = emptyList(),
        marks: List<ParkingMark> = emptyList(),
        header: ExportHeader = anExportHeader(range = ExportRange(null, null, "all")),
    ): String {
        val locLog = FakeLocRepository().also { log -> locs.forEach { log.save(it) } }
        val estimateLog = FakeActivityEstimateRepository().also { log -> estimates.forEach { log.save(it) } }
        val labelLog = FakeLabelRepository().also { log -> labels.forEach { log.add(it) } }
        val markLog = FakeParkingMarkRepository().also { log -> marks.forEach { log.addMark(it) } }
        return StringBuilder().also { ExportWriter(locLog, estimateLog, labelLog, markLog).write(it, header, exportTestSettings(), Duration.ZERO) }.toString()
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
            listOf(Loc(52.5, 5.25, 3.5f, 110.5, 1.25f, 270.0f, Instant.parse("2026-03-29T01:00:00.007Z"), "fused")),
            ok(text).locs,
        )
    }

    @Test
    fun aVersion1FileHasNoLabelsOrParkingMarks() {
        val text = checkNotNull(javaClass.getResourceAsStream("/export/golden-v1.json")).use { it.readBytes().toString(Charsets.UTF_8) }

        val file = ok(text)

        assertEquals(emptyList<Label>(), file.labels)
        assertEquals(emptyList<ParkingMark>(), file.parkingMarks)
    }

    @Test
    fun theCommittedFormatVersion2FileIsRead() {
        val text = checkNotNull(javaClass.getResourceAsStream("/export/golden-v2.json")).use { it.readBytes().toString(Charsets.UTF_8) }

        val file = ok(text)

        assertEquals(3, file.locs.size)
        assertEquals(
            listOf(
                Label(
                    0, Instant.parse("2026-03-28T23:00:00Z").toEpochMilli(), Instant.parse("2026-03-29T00:30:00Z").toEpochMilli(), LabelClass.VEHICLE, null,
                    Instant.parse("2026-03-28T22:00:00Z").toEpochMilli(), Instant.parse("2026-03-28T22:00:00Z").toEpochMilli(),
                ),
                Label(
                    0, Instant.parse("2026-03-29T00:30:00Z").toEpochMilli(), Instant.parse("2026-03-29T01:30:00Z").toEpochMilli(), LabelClass.ON_FOOT, "to \"work\"",
                    Instant.parse("2026-03-29T00:00:00Z").toEpochMilli(), Instant.parse("2026-03-29T00:10:00Z").toEpochMilli(),
                ),
            ),
            file.labels,
        )
        assertEquals(
            listOf(ParkingMark(0, Instant.parse("2026-03-29T01:00:00Z").toEpochMilli(), 52.0, 5.0, "garage", Instant.parse("2026-03-29T01:05:00Z").toEpochMilli())),
            file.parkingMarks,
        )
    }

    @Test
    fun labelsAndParkingMarksSurviveTheRoundTrip() = runTest {
        val labels = listOf(
            Label(1, 1_767_225_600_123, 1_767_225_660_456, LabelClass.BICYCLE, "né \u00e9", 1_767_225_000_000, 1_767_225_100_000),
            Label(2, 1_767_226_000_000, 1_767_226_100_000, LabelClass.STILL, null, 5, 6),
        )
        val marks = listOf(ParkingMark(1, 1_767_225_700_000, 52.1234567, 4.7654321, "level 2", 1_767_225_800_000))

        val file = ok(export(emptyList(), labels = labels, marks = marks))

        assertEquals(labels.map { it.copy(id = 0) }, file.labels)
        assertEquals(marks.map { it.copy(id = 0) }, file.parkingMarks)
    }

    @Test
    fun aLabelWithAnUnknownClassRefusesTheWholeFile() {
        val text = checkNotNull(javaClass.getResourceAsStream("/export/golden-v2.json")).use { it.readBytes().toString(Charsets.UTF_8) }.replace("\"VEHICLE\"", "\"HOVERCRAFT\"")

        assertEquals(true, reader.read(text) is ExportReadResult.Invalid)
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
    fun anExportCutOffOrDamagedAnywhereIsRefusedWithoutThrowing() = runTest {
        val whole = export(listOf(loc("2026-12-21T17:28:32.120Z")))
        val damage = listOf("", "{", "}", "[", "]", ",", ":", "\"", "\\", "\\u12", "x")
        val random = java.util.Random(1)

        repeat(whole.length) { length -> reader.read(whole.take(length)) }
        repeat(20_000) {
            val at = random.nextInt(whole.length)
            reader.read(whole.substring(0, at) + damage[random.nextInt(damage.size)] + whole.substring(at + random.nextInt(2)))
        }
    }
}

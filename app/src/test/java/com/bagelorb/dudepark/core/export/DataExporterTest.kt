package com.bagelorb.dudepark.core.export

import com.bagelorb.dudepark.core.data.LocRepository
import com.bagelorb.dudepark.core.data.OwnData
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeClassCorrectionRepository
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeParkingMarkRepository
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.exportTestSpec
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.rules.TemporaryFolder

@Category(TestKind.Logic::class)
class DataExporterTest {
    @get:Rule
    val folder = TemporaryFolder()

    // 2026-12-21 18:30 in Amsterdam (17:30 UTC)
    private val clock = Clock.fixed(Instant.parse("2026-12-21T17:30:00Z"), ZoneId.of("Europe/Amsterdam"))
    private val locs = FakeLocRepository()
    private val estimates = FakeActivityEstimateRepository()
    private val settings = testSettingsRepository(spec = exportTestSpec)
    private val streams = mutableMapOf<String, ByteArrayOutputStream>()
    private var openFails = false
    private val app = ExportApp("0.2-66822f2", 1036427, "66822f2", 2)
    private val device = ExportDevice("SM-S731B", 35)

    private fun exporter(cacheDir: File = folder.newFolder(), estimateLookback: java.time.Duration = java.time.Duration.ofMinutes(2)) = DataExporter(
        OwnData(locs, estimates, FakeParkingMarkRepository(), settings, FakeClassCorrectionRepository()), app, device, clock, cacheDir, { estimateLookback },
        openOutput = { uri ->
            if (openFails) throw IOException("no permission")
            streams.getOrPut(uri) { ByteArrayOutputStream() }
        },
        log = { },
        dispatcher = Dispatchers.Unconfined,
    )

    private fun minutesAgo(minutes: Long) = clock.instant().minusSeconds(minutes * 60)

    private suspend fun saveLocAgo(minutes: Long): Loc = aLoc(time = minutesAgo(minutes)).also { locs.save(it) }

    @Test
    fun theFileNameHasTheFirstAndLastLocalDayOfTheRange() = runTest {
        assertEquals("dudepark-export-2026-12-20_2026-12-21.json", exporter().fileName(TimeFilter.Last24Hours))
        assertEquals("dudepark-export-2026-12-21_2026-12-21.json", exporter().fileName(TimeFilter.Today))
        assertEquals("dudepark-export-2026-12-15_2026-12-21.json", exporter().fileName(TimeFilter.Last7Days))
        assertEquals("dudepark-export-2026-12-01_2026-12-03.json", exporter().fileName(TimeFilter.Custom(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 3))))
    }

    @Test
    fun theFileNameOfAllStartsAtMyOldestLocAndWithoutLocsAtToday() = runTest {
        assertEquals("dudepark-export-2026-12-21_2026-12-21.json", exporter().fileName(TimeFilter.All))
        saveLocAgo(60 * 24 * 5)
        assertEquals("dudepark-export-2026-12-16_2026-12-21.json", exporter().fileName(TimeFilter.All))
    }

    @Test
    fun theCountsAreTheRowsTheFileWillHold() = runTest {
        saveLocAgo(60)
        saveLocAgo(30)
        saveLocAgo(60 * 48) // older than a day
        estimates.save(ActivityEstimate(minutesAgo(60), mapOf(ActivityType.STILL to 90)))
        estimates.save(ActivityEstimate(minutesAgo(60 * 24 + 1), mapOf(ActivityType.STILL to 90))) // just before the range: the lookback keeps it
        estimates.save(ActivityEstimate(minutesAgo(60 * 24 + 10), mapOf(ActivityType.STILL to 90))) // too far before

        assertEquals(ExportCounts(locs = 2, estimates = 2), exporter().counts(TimeFilter.Last24Hours))
    }

    @Test
    fun sharingWritesAFileInTheCacheExportsFolderThatReadsBack() = runTest {
        val loc = saveLocAgo(60)

        val file = exporter(folder.newFolder("share")).writeToCache(TimeFilter.Last24Hours)

        assertEquals("dudepark-export-2026-12-20_2026-12-21.json", file.name)
        assertEquals("exports", file.parentFile?.name)
        val read = (ExportReader(exportTestSpec) { }.read(file.readText()) as ExportReadResult.Ok).file
        assertEquals(listOf(loc), read.locs)
        assertEquals(device, read.header.device)
        assertEquals(app, read.header.app)
        assertEquals(ZoneId.of("Europe/Amsterdam"), read.header.zone)
        assertEquals(ExportRange(minutesAgo(60 * 24), null, "last24h"), read.header.range)
        assertEquals(clock.instant(), read.header.exportedAt)
    }

    @Test
    fun anOlderExportInTheCacheIsRemovedSoLocationHistoryDoesNotPileUp() = runTest {
        val cache = folder.newFolder("pile")
        val exporter = exporter(cache)
        val old = File(cache, "exports/dudepark-export-2026-01-01_2026-01-01.json").also {
            it.parentFile?.mkdirs()
            it.writeText("old")
        }

        exporter.writeToCache(TimeFilter.All)

        assertFalse(old.exists())
    }

    @Test
    fun savingWritesTheSameTextToTheChosenDocument() = runTest {
        saveLocAgo(60)
        val exporter = exporter()

        assertTrue(exporter.writeToDocument(TimeFilter.Last24Hours, "content://docs/1"))

        val text = streams.getValue("content://docs/1").toString(Charsets.UTF_8)
        assertEquals(exporter.writeToCache(TimeFilter.Last24Hours).readText(), text)
    }

    @Test
    fun aDocumentThatCannotBeOpenedFailsWithoutThrowing() = runTest {
        openFails = true

        assertFalse(exporter().writeToDocument(TimeFilter.All, "content://docs/1"))
    }

    @Test
    fun aFailureWhileWritingTheDocumentIsReportedNotThrown() = runTest {
        saveLocAgo(60)
        val cache = folder.newFolder("fail")
        val failing = object : OutputStream() {
            override fun write(b: Int) = throw IOException("disk full")
        }
        val exporter = DataExporter(
            OwnData(locs, estimates, FakeParkingMarkRepository(), settings, FakeClassCorrectionRepository()), app, device, clock, cache, { java.time.Duration.ZERO },
            openOutput = { failing }, log = { }, dispatcher = Dispatchers.Unconfined,
        )

        assertFalse(exporter.writeToDocument(TimeFilter.All, "content://docs/1"))
    }

    @Test
    fun aFailureWhileWritingToTheCacheThrowsAndLeavesNoPartialFile() = runTest {
        val cache = folder.newFolder("partial")
        val failing = object : LocRepository by locs {
            override suspend fun readInChunks(window: TimeWindow, chunkSize: Int, consume: suspend (List<Loc>) -> Unit) = error("database closed")
        }
        val exporter = DataExporter(
            OwnData(failing, estimates, FakeParkingMarkRepository(), settings, FakeClassCorrectionRepository()), app, device, clock, cache,
            { java.time.Duration.ZERO }, openOutput = { error("unused") }, log = { }, dispatcher = Dispatchers.Unconfined,
        )

        assertTrue(runCatching { exporter.writeToCache(TimeFilter.All) }.exceptionOrNull() is IllegalStateException)
        assertEquals(emptyList<String>(), File(cache, DataExporter.EXPORT_DIR).list()!!.toList())
    }
}

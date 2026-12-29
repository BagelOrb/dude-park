package com.bagelorb.dudepark.core.export

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.data.OwnData
import com.bagelorb.dudepark.core.data.RoomActivityEstimateRepository
import com.bagelorb.dudepark.core.data.RoomClassCorrectionRepository
import com.bagelorb.dudepark.core.data.RoomLocRepository
import com.bagelorb.dudepark.core.data.RoomParkingMarkRepository
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.datasource.DataSource
import com.bagelorb.dudepark.core.datasource.OpenResult
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.LatLon
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.LocExtra
import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.settings.SettingsRepository
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeClassCorrectionRepository
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeParkingMarkRepository
import com.bagelorb.dudepark.core.testing.FakeSettingsDocuments
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import com.bagelorb.dudepark.core.testing.testSettingsSpec
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** One phone exports from its Room database; another opens the text into its `imported.db`: the same rows come out. */
@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Database::class)
class ExportImportEndToEndTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var senderDatabase: DudeParkDatabase
    private lateinit var directory: File

    @Before
    fun setUp() {
        senderDatabase = Room.inMemoryDatabaseBuilder(context, DudeParkDatabase::class.java).allowMainThreadQueries().build()
        directory = folder.newFolder("databases")
    }

    @After
    fun tearDown() = senderDatabase.close()

    private val clock = Clock.fixed(Instant.parse("2026-12-21T17:30:00Z"), ZoneId.of("Europe/Amsterdam"))

    private fun loc(minutesAgo: Long, latitude: Double) = Loc(
        latitude = latitude, longitude = 4.8951679, accuracyMeters = 3.5f, altitudeMeters = 12.25, speedMetersPerSecond = 1.5f,
        bearingDegrees = 90f, time = clock.instant().minusSeconds(minutesAgo * 60).plusMillis(123), provider = "fused", extra = null,
    )

    private fun exporter(locs: RoomLocRepository, estimates: RoomActivityEstimateRepository, settings: SettingsRepository, out: ByteArrayOutputStream) =
        DataExporter(
            OwnData(locs, estimates, RoomParkingMarkRepository(senderDatabase.parkingMarkDao(), clock), settings, RoomClassCorrectionRepository(senderDatabase.classCorrectionDao(), clock)), ExportApp("0.2-abc", 1, "abc", 2), ExportDevice("Pixel 9", 35), clock, folder.newFolder(),
            { Duration.ofMinutes(2) }, openOutput = { out }, log = { }, dispatcher = Dispatchers.Unconfined,
        )

    @Test
    fun aFileExportedByOnePhoneOpensOnAnotherWithTheSameRows() = runTest {
        val locs = RoomLocRepository(senderDatabase.locDao())
        val estimates = RoomActivityEstimateRepository(senderDatabase.activityEstimateDao())
        val sentLocs = listOf(loc(120, 52.1).copy(extra = LocExtra(0.3f)), loc(60, 52.2), loc(1, 52.3))
        sentLocs.forEach { locs.save(it) }
        locs.save(loc(60 * 48, 1.0)) // outside the range
        val sentEstimate = ActivityEstimate(clock.instant().minusSeconds(3600), mapOf(ActivityType.WALKING to 80, ActivityType.ON_FOOT to 85))
        estimates.save(sentEstimate)
        val hour = 3_600_000L
        RoomParkingMarkRepository(senderDatabase.parkingMarkDao(), clock).add(clock.millis() - hour, LatLon(52.5, 4.5), "garage")
        val corrections = RoomClassCorrectionRepository(senderDatabase.classCorrectionDao(), clock)
        val now = clock.millis()
        corrections.add(now - 60 * hour, now - 50 * hour, ActivityClass.STILL) // outside the range
        val sentCorrection = corrections.add(now - 25 * hour, now - 23 * hour, ActivityClass.ON_FOOT)
        val out = ByteArrayOutputStream()
        val senderSettings = testSettingsRepository()
        assertTrue(exporter(locs, estimates, senderSettings, out).writeToDocument(TimeFilter.Last24Hours, "content://out"))

        // The other phone: its own (empty) log and settings, and the file as text.
        val documents = FakeSettingsDocuments().also { it.files["content://in/dudepark.json"] = out.toString(Charsets.UTF_8) }
        val receiverSettings = testSettingsRepository(documents = documents)
        val source = DataSource(
            own = OwnData(FakeLocRepository(), FakeActivityEstimateRepository(), FakeParkingMarkRepository(), receiverSettings, FakeClassCorrectionRepository()),
            store = RoomImportStore(context, directory), reader = ExportReader(testSettingsSpec) { }, documents = documents,
            displayName = { "dudepark.json" }, log = { }, scope = CoroutineScope(Dispatchers.Unconfined), dispatcher = Dispatchers.Unconfined,
        )

        assertEquals(OpenResult.Opened, source.open("content://in/dudepark.json"))

        assertEquals(sentLocs, source.locs.observeAll().first())
        assertEquals(listOf(sentEstimate), source.estimates.observeAll().first())
        assertTrue(File(directory, "imported.db").isFile)
        assertEquals(listOf("garage"), source.parkingMarks.observeBetween(TimeWindow(null, null)).first().map { it.note })
        assertEquals(listOf(sentCorrection.copy(id = 1)), source.classCorrections.observeAll().first())
        assertEquals(null, source.classCorrections.add(0, 1, ActivityClass.STILL))
        assertFalse(source.classCorrections.deleteOverlapping(0, now))

        source.close()
        assertFalse(File(directory, "imported.db").exists())
    }
}

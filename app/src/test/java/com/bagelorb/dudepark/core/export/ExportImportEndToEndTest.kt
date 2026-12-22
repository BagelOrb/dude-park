package com.bagelorb.dudepark.core.export

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.data.RoomActivityEstimateRepository
import com.bagelorb.dudepark.core.data.RoomLabelRepository
import com.bagelorb.dudepark.core.data.RoomLocationFixRepository
import com.bagelorb.dudepark.core.data.RoomParkingMarkRepository
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.datasource.DataSource
import com.bagelorb.dudepark.core.datasource.OpenResult
import com.bagelorb.dudepark.core.labels.LabelEditor
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.core.model.LocationFix
import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.settings.SettingsRepository
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeLabelRepository
import com.bagelorb.dudepark.core.testing.FakeLocationFixRepository
import com.bagelorb.dudepark.core.testing.FakeParkingMarkRepository
import com.bagelorb.dudepark.core.testing.FakeSettingsDocuments
import com.bagelorb.dudepark.core.testing.InMemorySettingsStore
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
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** One phone exports from its Room database; another opens the text into its `imported.db`: the same rows come out. */
@RunWith(RobolectricTestRunner::class)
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

    private fun fix(minutesAgo: Long, latitude: Double) = LocationFix(
        latitude = latitude, longitude = 4.8951679, accuracyMeters = 3.5f, altitudeMeters = 12.25, speedMetersPerSecond = 1.5f,
        bearingDegrees = 90f, time = clock.instant().minusSeconds(minutesAgo * 60).plusMillis(123), provider = "fused",
    )

    private fun exporter(fixes: RoomLocationFixRepository, estimates: RoomActivityEstimateRepository, settings: SettingsRepository, out: ByteArrayOutputStream) =
        DataExporter(
            fixes, estimates, RoomLabelRepository(senderDatabase.labelDao()), RoomParkingMarkRepository(senderDatabase.parkingMarkDao(), clock), settings, ExportApp("0.2-abc", 1, "abc", 2), ExportDevice("Pixel 9", 35), clock, folder.newFolder(),
            { Duration.ofMinutes(2) }, openOutput = { out }, log = { }, dispatcher = Dispatchers.Unconfined,
        )

    @Test
    fun aFileExportedByOnePhoneOpensOnAnotherWithTheSameRows() = runTest {
        val fixes = RoomLocationFixRepository(senderDatabase.locationFixDao())
        val estimates = RoomActivityEstimateRepository(senderDatabase.activityEstimateDao())
        val sentFixes = listOf(fix(120, 52.1), fix(60, 52.2), fix(1, 52.3))
        sentFixes.forEach { fixes.save(it) }
        fixes.save(fix(60 * 48, 1.0)) // outside the range
        val sentEstimate = ActivityEstimate(clock.instant().minusSeconds(3600), mapOf(ActivityType.WALKING to 80, ActivityType.ON_FOOT to 85))
        estimates.save(sentEstimate)
        // A label that began 26 h ago and ended 22 h ago (the range starts 24 h ago), a label inside it, and a parking mark.
        val editor = LabelEditor(senderDatabase, clock) { Duration.ofMinutes(5) }
        val hour = 3_600_000L
        editor.assign(clock.millis() - 26 * hour, clock.millis() - 22 * hour, LabelClass.VEHICLE, "commute")
        editor.assign(clock.millis() - 2 * hour, clock.millis() - hour, LabelClass.ON_FOOT)
        RoomParkingMarkRepository(senderDatabase.parkingMarkDao(), clock).add(clock.millis() - hour, 52.5, 4.5, "garage")
        val out = ByteArrayOutputStream()
        val senderSettings = SettingsRepository(testSettingsSpec, InMemorySettingsStore(), FakeSettingsDocuments()) { }
        assertTrue(exporter(fixes, estimates, senderSettings, out).writeToDocument(TimeFilter.Last24Hours, "content://out"))

        // The other phone: its own (empty) log and settings, and the file as text.
        val documents = FakeSettingsDocuments().also { it.files["content://in/dudepark.json"] = out.toString(Charsets.UTF_8) }
        val receiverSettings = SettingsRepository(testSettingsSpec, InMemorySettingsStore(), documents) { }
        val source = DataSource(
            ownFixes = FakeLocationFixRepository(), ownEstimates = FakeActivityEstimateRepository(),
            ownLabels = FakeLabelRepository(), ownParkingMarks = FakeParkingMarkRepository(), ownSettings = receiverSettings,
            store = RoomImportStore(context, directory), reader = ExportReader(testSettingsSpec) { }, documents = documents,
            displayName = { "dudepark.json" }, log = { }, scope = CoroutineScope(Dispatchers.Unconfined), dispatcher = Dispatchers.Unconfined,
        )

        assertEquals(OpenResult.Opened, source.open("content://in/dudepark.json"))

        assertEquals(sentFixes, source.fixes.observeAll().first())
        assertEquals(listOf(sentEstimate), source.estimates.observeAll().first())
        assertTrue(File(directory, "imported.db").isFile)
        val importedLabels = source.labels.observeBetween(TimeWindow(null, null)).first()
        assertEquals(listOf(clock.millis() - 24 * hour, clock.millis() - 2 * hour), importedLabels.map { it.startMillis }) // the first one clipped to the range
        assertEquals(listOf("commute", null), importedLabels.map { it.note })
        assertEquals(listOf("garage"), source.parkingMarks.observeBetween(TimeWindow(null, null)).first().map { it.note })

        source.close()
        assertFalse(File(directory, "imported.db").exists())
    }
}

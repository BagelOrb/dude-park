package com.bagelorb.dudepark.core.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.bagelorb.dudepark.core.data.RoomActivityEstimateRepository
import com.bagelorb.dudepark.core.data.RoomLabelRepository
import com.bagelorb.dudepark.core.data.RoomLocationFixRepository
import com.bagelorb.dudepark.core.data.RoomParkingMarkRepository
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.database.SettingsSnapshotEntity
import com.bagelorb.dudepark.core.database.toEntity
import com.bagelorb.dudepark.core.labels.LabelEditor
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.settings.SettingsSnapshot
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.aFix
import java.io.File
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Restores real backup files into a real in-memory database. */
@RunWith(RobolectricTestRunner::class)
class BackupRestorerTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), DudeParkDatabase::class.java)

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var live: DudeParkDatabase
    private lateinit var fixes: RoomLocationFixRepository
    private lateinit var estimates: RoomActivityEstimateRepository
    private lateinit var restorer: BackupRestorer
    private val files = mutableMapOf<String, File>()
    private val cacheDir = File(context.cacheDir, "restore-test")

    @Before
    fun setUp() {
        live = Room.inMemoryDatabaseBuilder(context, DudeParkDatabase::class.java).allowMainThreadQueries().build()
        fixes = RoomLocationFixRepository(live.locationFixDao())
        estimates = RoomActivityEstimateRepository(live.activityEstimateDao())
        restorer = BackupRestorer(context, live, { uri -> files.getValue(uri).inputStream() }, cacheDir, Dispatchers.Unconfined)
    }

    @After
    fun tearDown() = live.close()

    private fun time(minute: Int) = Instant.parse("2026-01-01T10:00:00Z").plusSeconds(60L * minute)

    /** A backup file written by a real current-version database. */
    private fun backupFile(name: String, fixTimes: List<Int>, estimateTimes: List<Int> = emptyList(), settings: SettingsSnapshotEntity? = null): String = runBlocking {
        val file = context.getDatabasePath(name)
        val db = Room.databaseBuilder(context, DudeParkDatabase::class.java, file.absolutePath).build()
        fixTimes.forEach { RoomLocationFixRepository(db.locationFixDao()).save(aFix(latitude = 50.0 + it, time = time(it))) }
        estimateTimes.forEach { RoomActivityEstimateRepository(db.activityEstimateDao()).save(ActivityEstimate(time(it), mapOf(ActivityType.STILL to 90))) }
        settings?.let { db.settingsSnapshotDao().upsert(it) }
        db.close()
        files[name] = file
        name
    }

    @Test
    fun fixesAndEstimatesOfTheBackupAreAddedToTheLiveDatabase() = runBlocking {
        val result = restorer.restore(backupFile("b", fixTimes = listOf(1, 2, 3), estimateTimes = listOf(1, 2)))

        assertEquals(RestoreResult.Restored(fixesAdded = 3, fixesSkipped = 0, estimatesAdded = 2, estimatesSkipped = 0), result)
        assertEquals(listOf(51.0, 52.0, 53.0), fixes.observeAll().first().map { it.latitude })
        assertEquals(listOf(time(1), time(2)), estimates.observeAll().first().map { it.time })
    }

    @Test
    fun rowsWhoseTimeAlreadyExistsAreSkipped() = runBlocking {
        fixes.save(aFix(latitude = 1.0, time = time(2)))
        estimates.save(ActivityEstimate(time(1), mapOf(ActivityType.WALKING to 50)))

        val result = restorer.restore(backupFile("b", fixTimes = listOf(1, 2, 3), estimateTimes = listOf(1, 2)))

        assertEquals(RestoreResult.Restored(fixesAdded = 2, fixesSkipped = 1, estimatesAdded = 1, estimatesSkipped = 1), result)
        assertEquals(listOf(51.0, 1.0, 53.0), fixes.observeAll().first().map { it.latitude })
    }

    @Test
    fun restoringTheSameBackupTwiceAddsNothingTheSecondTime() = runBlocking {
        val uri = backupFile("b", fixTimes = listOf(1, 2), estimateTimes = listOf(1))
        restorer.restore(uri)

        val second = restorer.restore(uri)

        assertEquals(RestoreResult.Restored(fixesAdded = 0, fixesSkipped = 2, estimatesAdded = 0, estimatesSkipped = 1), second)
        assertEquals(2, fixes.observeAll().first().size)
    }

    @Test
    fun aVersion1BackupIsMigratedAndItsFixesAreAdded() = runBlocking {
        val name = "v1-backup"
        helper.createDatabase(name, 1).use { db ->
            db.execSQL(
                "INSERT INTO location_fix (latitude, longitude, accuracy_meters, altitude_meters, speed_mps, bearing_degrees, time_millis, provider) " +
                    "VALUES (52.5, 4.5, 3.0, NULL, NULL, NULL, ${time(5).toEpochMilli()}, 'fused')",
            )
        }
        files[name] = context.getDatabasePath(name)

        val result = restorer.restore(name)

        assertEquals(RestoreResult.Restored(fixesAdded = 1, fixesSkipped = 0, estimatesAdded = 0, estimatesSkipped = 0), result)
        assertEquals(52.5, fixes.observeAll().first().single().latitude, 0.0)
    }

    @Test
    fun aBackupWithANewerVersionIsRefusedAndNothingIsAdded() = runBlocking {
        val file = context.getDatabasePath("future")
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { it.version = DudeParkDatabase.VERSION + 1 }
        files["future"] = file

        val result = restorer.restore("future")

        assertEquals(RestoreResult.TooNew(fileVersion = DudeParkDatabase.VERSION + 1, appVersion = DudeParkDatabase.VERSION), result)
        assertTrue(fixes.observeAll().first().isEmpty())
    }

    @Test
    fun aFileThatIsNotADatabaseGivesAnErrorWithoutCrashing() = runBlocking {
        files["text"] = File(context.cacheDir, "not-a-db.txt").apply { writeText("this is not a sqlite database, just some text ".repeat(50)) }

        assertEquals(RestoreResult.Unreadable, restorer.restore("text"))
    }

    @Test
    fun aDatabaseThatIsNotADudeParkBackupGivesAnErrorWithoutCrashing() = runBlocking {
        val file = context.getDatabasePath("other")
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use {
            it.execSQL("CREATE TABLE note (text TEXT)")
            it.version = 1
        }
        files["other"] = file

        assertEquals(RestoreResult.Unreadable, restorer.restore("other"))
    }

    @Test
    fun theCacheCopyIsGoneAfterASuccessfulRestore() = runBlocking {
        restorer.restore(backupFile("b", fixTimes = listOf(1)))

        assertEquals(emptyList<String>(), cacheDir.list()?.toList().orEmpty())
    }

    @Test
    fun theCacheCopyIsGoneAfterAnUnreadableFile() = runBlocking {
        files["text"] = File(context.cacheDir, "not-a-db.txt").apply { writeText("not a database ".repeat(50)) }
        restorer.restore("text")

        assertEquals(emptyList<String>(), cacheDir.list()?.toList().orEmpty())
    }

    @Test
    fun aFailureInTheLiveDatabaseIsNotReportedAsAnUnreadableFile() = runBlocking {
        val uri = backupFile("b", fixTimes = listOf(1))
        live.close()

        assertEquals(RestoreResult.Failed, restorer.restore(uri))
    }

    @Test
    fun aUriThatCannotBeOpenedGivesAnError() = runBlocking {
        assertEquals(RestoreResult.Unreadable, BackupRestorer(context, live, { error("gone") }, File(context.cacheDir, "r"), Dispatchers.Unconfined).restore("x"))
    }

    private fun label(from: Int, to: Int, cls: LabelClass = LabelClass.VEHICLE) =
        Label(0, time(from).toEpochMilli(), time(to).toEpochMilli(), cls, "n", 11, 22)

    private fun mark(minute: Int, lat: Double) = ParkingMark(0, time(minute).toEpochMilli(), lat, 4.0, null, 33)

    /** A backup file with labels and parking marks, written the way the editor would (so ids start at 1). */
    private fun backupWith(name: String, labels: List<Label>, marks: List<ParkingMark>): String = runBlocking {
        val file = context.getDatabasePath(name)
        val db = Room.databaseBuilder(context, DudeParkDatabase::class.java, file.absolutePath).build()
        db.labelDao().insertAll(labels.mapIndexed { index, label -> label.copy(id = index + 1L).toEntity() })
        db.parkingMarkDao().insertAll(marks.map { it.toEntity() })
        db.close()
        files[name] = file
        name
    }

    private val liveLabels get() = runBlocking { RoomLabelRepository(live.labelDao()).observeBetween(TimeWindow(null, null)).first() }

    @Test
    fun backupLabelsAreAddedWithFreshIdsAndParkingMarksToo() = runBlocking {
        val result = restorer.restore(backupWith("b", listOf(label(0, 10), label(20, 30, LabelClass.STILL)), listOf(mark(5, 50.0))))

        assertEquals(RestoreResult.Restored(0, 0, 0, 0, labelsAdded = 2, labelsSkipped = 0, marksAdded = 1, marksSkipped = 0), result)
        assertEquals(listOf(LabelClass.VEHICLE, LabelClass.STILL), liveLabels.map { it.labelClass })
        assertEquals(listOf(50.0), RoomParkingMarkRepository(live.parkingMarkDao(), TestClock()).observeBetween(TimeWindow(null, null)).first().map { it.latitude })
    }

    @Test
    fun aBackupLabelOverlappingALiveOneIsClippedAndLiveWins() = runBlocking {
        LabelEditor(live, TestClock()) { Duration.ofMinutes(5) }.assign(time(10).toEpochMilli(), time(20).toEpochMilli(), LabelClass.STILL)

        val result = restorer.restore(backupWith("b", listOf(label(0, 15), label(30, 40)), emptyList())) as RestoreResult.Restored

        assertEquals(2, result.labelsAdded)
        assertEquals(
            listOf(time(0) to time(10), time(10) to time(20), time(30) to time(40)),
            liveLabels.map { Instant.ofEpochMilli(it.startMillis) to Instant.ofEpochMilli(it.endMillis) },
        )
        assertEquals(LabelClass.STILL, liveLabels[1].labelClass)
    }

    @Test
    fun aBackupLabelCoveredByLiveOnesIsSkipped() = runBlocking {
        LabelEditor(live, TestClock()) { Duration.ofMinutes(5) }.assign(time(0).toEpochMilli(), time(30).toEpochMilli(), LabelClass.STILL)

        val result = restorer.restore(backupWith("b", listOf(label(5, 10)), emptyList()))

        assertEquals(RestoreResult.Restored(0, 0, 0, 0, labelsAdded = 0, labelsSkipped = 1), result)
    }

    @Test
    fun restoringTheSameBackupTwiceAddsNoLabelsOrMarksTheSecondTime() = runBlocking {
        val uri = backupWith("b", listOf(label(0, 10)), listOf(mark(5, 50.0)))
        restorer.restore(uri)

        val second = restorer.restore(uri)

        assertEquals(RestoreResult.Restored(0, 0, 0, 0, labelsAdded = 0, labelsSkipped = 1, marksAdded = 0, marksSkipped = 1), second)
        assertEquals(1, liveLabels.size)
    }

    @Test
    fun restoringClearsTheUndoAndRedoStacks() = runBlocking {
        val editor = LabelEditor(live, TestClock()) { Duration.ofMinutes(5) }
        editor.assign(time(0).toEpochMilli(), time(5).toEpochMilli(), LabelClass.STILL)
        editor.assign(time(10).toEpochMilli(), time(15).toEpochMilli(), LabelClass.STILL)
        editor.undo()
        val withHistory = BackupRestorer(context, live, { uri -> files.getValue(uri).inputStream() }, cacheDir, Dispatchers.Unconfined, replacing = editor::replaceData)

        withHistory.restore(backupFile("b", fixTimes = listOf(1)))

        assertEquals(0, editor.undoDepth)
        assertEquals(0, editor.redoDepth)
    }

    @Test
    fun aRefusedRestoreKeepsTheUndoStack() = runBlocking {
        val editor = LabelEditor(live, TestClock()) { Duration.ofMinutes(5) }
        editor.assign(time(0).toEpochMilli(), time(5).toEpochMilli(), LabelClass.STILL)
        files["text"] = File(context.cacheDir, "not-a-db.txt").apply { writeText("not a database ".repeat(50)) }
        val withHistory = BackupRestorer(context, live, { uri -> files.getValue(uri).inputStream() }, cacheDir, Dispatchers.Unconfined, replacing = editor::replaceData)

        withHistory.restore("text")

        assertEquals(1, editor.undoDepth)
    }

    @Test
    fun theSettingsOfTheBackupAreCarriedInTheResult() = runBlocking {
        val saved = Instant.parse("2026-12-20T08:00:00Z")
        val json = """{"version":1,"values":{"detection.maxGapMinutes":9}}"""

        val result = restorer.restore(backupFile("b", fixTimes = listOf(1), settings = SettingsSnapshotEntity(json = json, savedAt = saved.toEpochMilli())))

        assertEquals(SettingsSnapshot(json, saved), (result as RestoreResult.Restored).settings)
    }

    @Test
    fun theBackupsSettingsRowIsNeverCopiedIntoTheLiveDatabase() = runBlocking {
        restorer.restore(backupFile("b", fixTimes = listOf(1), settings = SettingsSnapshotEntity(json = "{}", savedAt = 5)))

        assertNull(live.settingsSnapshotDao().get())
    }

    @Test
    fun aBackupFromBeforeTheSettingsTableCarriesNoSettings() = runBlocking {
        val name = "v2-backup"
        helper.createDatabase(name, 2).use { db ->
            db.execSQL(
                "INSERT INTO location_fix (latitude, longitude, accuracy_meters, altitude_meters, speed_mps, bearing_degrees, time_millis, provider) " +
                    "VALUES (52.5, 4.5, 3.0, NULL, NULL, NULL, ${time(5).toEpochMilli()}, 'fused')",
            )
        }
        files[name] = context.getDatabasePath(name)

        val result = restorer.restore(name)

        assertEquals(RestoreResult.Restored(fixesAdded = 1, fixesSkipped = 0, estimatesAdded = 0, estimatesSkipped = 0, settings = null), result)
    }

    @Test
    fun aBackupWithoutASettingsRowCarriesNoSettings() = runBlocking {
        val result = restorer.restore(backupFile("b", fixTimes = listOf(1)))

        assertNull((result as RestoreResult.Restored).settings)
    }
}

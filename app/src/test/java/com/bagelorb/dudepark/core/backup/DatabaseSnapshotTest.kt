package com.bagelorb.dudepark.core.backup

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.data.RoomActivityEstimateRepository
import com.bagelorb.dudepark.core.data.RoomLocRepository
import com.bagelorb.dudepark.core.database.ClassCorrectionEntity
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.database.LOG_TABLES
import com.bagelorb.dudepark.core.database.LabelEntity
import com.bagelorb.dudepark.core.database.ParkPinEntity
import com.bagelorb.dudepark.core.database.ParkingMarkEntity
import com.bagelorb.dudepark.core.database.SettingsSnapshotEntity
import com.bagelorb.dudepark.core.database.SpotPhotoEntity
import com.bagelorb.dudepark.core.database.VehicleEntity
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import java.io.File
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The snapshot of a real database file, opened again as a plain SQLite file. */
@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Database::class)
class DatabaseSnapshotTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var live: DudeParkDatabase
    private val clock = TestClock()
    private lateinit var snapshot: DatabaseSnapshot
    private val cacheFile get() = File(context.cacheDir, "snapshot-test.db")

    @Before
    fun setUp() {
        live = Room.databaseBuilder(context, DudeParkDatabase::class.java, "snapshot-live.db").allowMainThreadQueries().build()
        snapshot = DatabaseSnapshot(live, cacheFile, clock)
    }

    @After
    fun tearDown() {
        live.close()
        context.deleteDatabase("snapshot-live.db")
    }

    private fun full() = checkNotNull(snapshot.take(BackupKind.FULL)).file

    private fun count(file: File, table: String): Int =
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use {
            it.rawQuery("SELECT COUNT(*) FROM $table", null).use { c ->
                c.moveToFirst()
                c.getInt(0)
            }
        }

    @Test
    fun theSnapshotHoldsTheLocsAndEstimatesOfTheLiveDatabase() = runBlocking {
        RoomLocRepository(live.locDao()).save(aLoc(time = Instant.parse("2026-01-01T10:00:00Z")))
        RoomLocRepository(live.locDao()).save(aLoc(time = Instant.parse("2026-01-01T10:01:00Z")))
        RoomActivityEstimateRepository(live.activityEstimateDao()).save(ActivityEstimate(Instant.parse("2026-01-01T10:00:00Z"), mapOf(ActivityType.STILL to 80)))

        val file = full()

        assertEquals(2, count(file, "location_fix"))
        assertEquals(1, count(file, "activity_estimate"))
    }

    @Test
    fun theSnapshotCarriesTheDatabaseVersion() {
        val file = full()

        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use {
            assertEquals(DudeParkDatabase.VERSION, it.version)
        }
    }

    @Test
    fun takingASnapshotAgainReplacesTheOldOne() = runBlocking {
        full()
        RoomLocRepository(live.locDao()).save(aLoc())

        assertEquals(1, count(full(), "location_fix"))
    }

    /** A database with something in every table, more than one row where that can be. */
    private fun fillEveryTable() = runBlocking {
        repeat(3) { RoomLocRepository(live.locDao()).save(aLoc(time = clock.instant().plusSeconds(60L * it))) }
        RoomActivityEstimateRepository(live.activityEstimateDao()).save(ActivityEstimate(clock.instant(), mapOf(ActivityType.STILL to 80)))
        live.settingsSnapshotDao().upsert(SettingsSnapshotEntity(json = "{}", savedAt = 5))
        live.labelDao().insertAll(listOf(LabelEntity(0, 1, 2, "CAR", null, 0, 0)))
        live.classCorrectionDao().insertAll(listOf(ClassCorrectionEntity(0, 1, 2, "CAR", 3)))
        live.parkingMarkDao().insert(ParkingMarkEntity(0, 1, 52.123456789012345, 4.5, "behind the \"shed\"; it's é", 2, 3.7f))
        val vehicle = live.vehicleDao().insert(VehicleEntity(0, "VEHICLE", 1, "Volvo", null, null, byteArrayOf(0, -1, 7), true, null))
        live.parkPinDao().insertAll(List(2) { ParkPinEntity(0, 1L + it, 52.0, 4.0, "VEHICLE", 2, null, null, vehicle) })
        live.spotPhotoDao().put(SpotPhotoEntity(SpotPhotoEntity.PIN, 1, ByteArray(1_900_000) { it.toByte() }))
        live.spotPhotoDao().put(SpotPhotoEntity(SpotPhotoEntity.PIN, 2, ByteArray(1_900_000) { 1 }))
    }

    /** All rows of [table], blobs as the bytes they hold. */
    private fun rows(file: File, table: String): List<List<Any?>> =
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use {
            it.rawQuery("SELECT * FROM $table", null).use { row ->
                List(row.count) { index ->
                    row.moveToPosition(index)
                    List(row.columnCount) { column ->
                        if (row.getType(column) == Cursor.FIELD_TYPE_BLOB) row.getBlob(column).toList() else row.getString(column)
                    }
                }
            }
        }

    private fun tables(file: File) = rows(file, "sqlite_master WHERE type = 'table' AND name NOT GLOB 'sqlite_*'").map { it[1] as String }

    @Test
    fun aSmallSnapshotHoldsEveryRowButTheLocsAndEstimates() {
        fillEveryTable()

        val small = checkNotNull(snapshot.take(BackupKind.SMALL)).file.copyTo(File(context.cacheDir, "small.db"), overwrite = true)

        val whole = full()
        assertEquals(tables(whole).toSet(), tables(small).toSet())
        assertEquals("all are filled, so the comparison says something", emptyList<String>(), tables(whole).filter { count(whole, it) == 0 })
        (tables(whole) - LOG_TABLES - "backup_copy").forEach { assertEquals(it, rows(whole, it), rows(small, it)) }
        LOG_TABLES.forEach { assertEquals(it, 0, count(small, it)) }
    }

    @Test
    fun roomOpensASmallSnapshotAsAnyOther() = runBlocking {
        fillEveryTable()
        val small = checkNotNull(snapshot.take(BackupKind.SMALL)).file

        val opened = Room.databaseBuilder(context, DudeParkDatabase::class.java, small.absolutePath).build()

        assertEquals(listOf("Volvo"), opened.vehicleDao().getAll().map { it.name })
        assertEquals(0, opened.locDao().getAll().size)
        opened.close()
    }

    @Test
    fun aSnapshotSaysWhatItIsAndWhenItWasMade() {
        fillEveryTable()

        BackupKind.entries.forEach { kind ->
            clock.advance(Duration.ofMinutes(1))
            val file = checkNotNull(snapshot.take(kind)).file
            val info = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use(CopyInfo::of)
            assertEquals(CopyInfo(kind, clock.instant()), info)
        }
    }

    @Test
    fun theContentOfASmallSnapshotChangesOnlyWithTheData() = runBlocking {
        fillEveryTable()
        val first = checkNotNull(snapshot.take(BackupKind.SMALL)).content
        clock.advance(Duration.ofDays(1))
        RoomLocRepository(live.locDao()).save(aLoc(time = clock.instant()))
        assertEquals("a loc is none of it", first, checkNotNull(snapshot.take(BackupKind.SMALL)).content)

        live.pinDetailsDao().setNote(1, "level 3")

        assertNotEquals(first, checkNotNull(snapshot.take(BackupKind.SMALL)).content)
    }

    @Test
    fun withoutAnythingButSettingsAndLocsThereIsNoSmallSnapshot() = runBlocking {
        live.settingsSnapshotDao().upsert(SettingsSnapshotEntity(json = "{}", savedAt = 5))
        RoomLocRepository(live.locDao()).save(aLoc())

        assertNull(snapshot.take(BackupKind.SMALL))
        assertFalse(cacheFile.exists())
    }

    @Test
    fun theDatabaseIsWritableAfterASmallSnapshot() = runBlocking {
        fillEveryTable()
        snapshot.take(BackupKind.SMALL)

        RoomLocRepository(live.locDao()).save(aLoc())

        assertEquals(4, live.locDao().getAll().size)
    }
}

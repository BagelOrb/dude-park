package com.bagelorb.dudepark.core.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.data.RoomActivityEstimateRepository
import com.bagelorb.dudepark.core.data.RoomLocRepository
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import java.io.File
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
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
    private lateinit var snapshot: DatabaseSnapshot
    private val cacheFile get() = File(context.cacheDir, "snapshot-test.db")

    @Before
    fun setUp() {
        live = Room.databaseBuilder(context, DudeParkDatabase::class.java, "snapshot-live.db").allowMainThreadQueries().build()
        snapshot = DatabaseSnapshot(live, cacheFile)
    }

    @After
    fun tearDown() {
        live.close()
        context.deleteDatabase("snapshot-live.db")
    }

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

        val file = snapshot.take()

        assertEquals(2, count(file, "location_fix"))
        assertEquals(1, count(file, "activity_estimate"))
    }

    @Test
    fun theSnapshotCarriesTheDatabaseVersion() {
        val file = snapshot.take()

        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use {
            assertEquals(DudeParkDatabase.VERSION, it.version)
        }
    }

    @Test
    fun takingASnapshotAgainReplacesTheOldOne() = runBlocking {
        snapshot.take()
        RoomLocRepository(live.locDao()).save(aLoc())

        assertEquals(1, count(snapshot.take(), "location_fix"))
    }
}

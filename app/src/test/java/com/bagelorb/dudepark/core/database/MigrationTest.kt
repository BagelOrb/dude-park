package com.bagelorb.dudepark.core.database

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Every exported database version is created with sample rows and migrated to the newest version.
 * When the version is raised, add a seeder for the new version to [seeders]; the loop covers the rest.
 */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), DudeParkDatabase::class.java)

    /** Writes the sample rows into a database that has the schema of the given version. */
    private val seeders: Map<Int, (SupportSQLiteDatabase) -> Unit> = mapOf(
        1 to ::seedFixes,
        2 to ::seedFixes,
        3 to ::seedFixes,
        4 to ::seedFixesLabelsAndMarks,
    )

    private fun seedFixes(db: SupportSQLiteDatabase) {
        SAMPLE_FIXES.forEach { (time, latitude) ->
            db.execSQL(
                "INSERT INTO location_fix (latitude, longitude, accuracy_meters, altitude_meters, speed_mps, " +
                    "bearing_degrees, time_millis, provider) VALUES ($latitude, 4.5, 3.5, NULL, 1.25, NULL, $time, 'fused')",
            )
        }
    }

    private fun seedFixesLabelsAndMarks(db: SupportSQLiteDatabase) {
        seedFixes(db)
        seedLabelsAndMarks(db)
    }

    private fun seedLabelsAndMarks(db: SupportSQLiteDatabase) {
        db.execSQL("INSERT INTO labels (start_millis, end_millis, label_class, note, created_millis, updated_millis) VALUES (1000, 61000, 'VEHICLE', 'to work', 5, 6)")
        db.execSQL("INSERT INTO parking_marks (time_millis, lat, lon, note, created_millis) VALUES (1000, 52.5, 4.5, 'here', 5)")
    }

    @Test
    fun everyVersionHasASeeder() {
        assertEquals((1..DudeParkDatabase.VERSION).toList(), seeders.keys.sorted())
    }

    @Test
    fun fixesSurviveTheMigrationFromEveryVersionToTheNewest() {
        for (from in 1..DudeParkDatabase.VERSION) {
            val name = "migration-from-$from"
            helper.createDatabase(name, from).use { seeders.getValue(from)(it) }

            helper.runMigrationsAndValidate(name, DudeParkDatabase.VERSION, true).use { db ->
                db.query("SELECT time_millis, latitude, accuracy_meters, speed_mps, provider FROM location_fix ORDER BY time_millis").use { cursor ->
                    val rows = buildList {
                        while (cursor.moveToNext()) add(cursor.getLong(0) to cursor.getDouble(1))
                    }
                    assertEquals("fixes migrated from version $from", SAMPLE_FIXES, rows)
                    cursor.moveToFirst()
                    assertEquals(3.5f, cursor.getFloat(2), 0f)
                    assertEquals(1.25f, cursor.getFloat(3), 0f)
                    assertEquals("fused", cursor.getString(4))
                }
                if (from >= LABELS_VERSION) assertSeededLabelsAndMarks(db)
            }
        }
    }

    @Test
    fun activityEstimateTableExistsAfterMigratingFromVersion1() {
        helper.createDatabase("to-latest", 1).close()

        helper.runMigrationsAndValidate("to-latest", DudeParkDatabase.VERSION, true).use { db ->
            db.query("SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'activity_estimate'").use {
                assertTrue(it.moveToFirst())
            }
        }
    }

    @Test
    fun labelsAndParkingMarksTablesAreEmptyAndWritableAfterMigratingFromVersion3() {
        helper.createDatabase("to-labels", 3).use { seedFixes(it) }

        helper.runMigrationsAndValidate("to-labels", DudeParkDatabase.VERSION, true).use { db ->
            seedLabelsAndMarks(db)
            assertSeededLabelsAndMarks(db)
        }
    }

    @Test
    fun settingsSnapshotTableExistsAndIsEmptyAfterMigratingFromVersion2() {
        helper.createDatabase("to-settings-snapshot", 2).use { seedFixes(it) }

        helper.runMigrationsAndValidate("to-settings-snapshot", DudeParkDatabase.VERSION, true).use { db ->
            db.query("SELECT COUNT(*) FROM settings_snapshot").use {
                assertTrue(it.moveToFirst())
                assertEquals(0, it.getInt(0))
            }
            db.query("SELECT COUNT(*) FROM location_fix").use {
                assertTrue(it.moveToFirst())
                assertEquals(SAMPLE_FIXES.size, it.getInt(0))
            }
        }
    }

    private fun assertSeededLabelsAndMarks(db: SupportSQLiteDatabase) {
        db.query("SELECT start_millis, end_millis, label_class, note FROM labels").use {
            assertTrue(it.moveToFirst())
            assertEquals(listOf("1000", "61000", "VEHICLE", "to work"), List(4, it::getString))
            assertEquals(1, it.count)
        }
        db.query("SELECT time_millis, lat, lon, note FROM parking_marks").use {
            assertTrue(it.moveToFirst())
            assertEquals(listOf("1000", "52.5", "4.5", "here"), List(4, it::getString))
            assertEquals(1, it.count)
        }
    }

    private companion object {
        /** The version that added the labels and parking marks. */
        const val LABELS_VERSION = 4

        val SAMPLE_FIXES = listOf(1_767_225_600_000L to 52.1, 1_767_225_660_000L to 52.2, 1_767_225_720_000L to 52.3)
    }
}

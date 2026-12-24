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

/** The rows of one table, each as column name to text. */
private typealias Rows = List<Map<String, String?>>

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
        1 to ::seedLocs,
        2 to ::seedLocs,
        3 to ::seedLocs,
        4 to ::seedLocsLabelsAndMarks,
        5 to ::seedLocsLabelsMarksAndPins,
        6 to ::seedEverythingWithExtra,
    )

    private fun seedLocs(db: SupportSQLiteDatabase) {
        SAMPLE_LOCS.forEach { (time, latitude) ->
            db.execSQL(
                "INSERT INTO location_fix (latitude, longitude, accuracy_meters, altitude_meters, speed_mps, " +
                    "bearing_degrees, time_millis, provider) VALUES ($latitude, 4.5, 3.5, NULL, 1.25, NULL, $time, 'fused')",
            )
        }
    }

    private fun seedLocsLabelsAndMarks(db: SupportSQLiteDatabase) {
        seedLocs(db)
        seedLabelsAndMarks(db)
    }

    private fun seedLocsLabelsMarksAndPins(db: SupportSQLiteDatabase) {
        seedLocsLabelsAndMarks(db)
        seedPins(db)
    }

    /** Version 6 rows: those of before, and one loc that has extra info. */
    private fun seedEverythingWithExtra(db: SupportSQLiteDatabase) {
        seedLocsLabelsMarksAndPins(db)
        db.execSQL("UPDATE location_fix SET extra = '$SAMPLE_EXTRA' WHERE time_millis = ${SAMPLE_LOCS.first().first}")
    }

    private fun seedPins(db: SupportSQLiteDatabase) {
        db.execSQL("INSERT INTO park_pins (time_millis, lat, lon, transport, created_millis, removed_millis, removed_by) VALUES (1000, 52.5, 4.5, 'BICYCLE', 5, NULL, NULL)")
        db.execSQL("INSERT INTO park_pins (time_millis, lat, lon, transport, created_millis, removed_millis, removed_by) VALUES (2000, 52.6, 4.5, 'VEHICLE', 5, 9, 'USER')")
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
    fun locsSurviveTheMigrationFromEveryVersionToTheNewest() {
        for (from in 1..DudeParkDatabase.VERSION) {
            val name = "migration-from-$from"
            helper.createDatabase(name, from).use { seeders.getValue(from)(it) }

            helper.runMigrationsAndValidate(name, DudeParkDatabase.VERSION, true).use { db ->
                db.query("SELECT time_millis, latitude, accuracy_meters, speed_mps, provider FROM location_fix ORDER BY time_millis").use { cursor ->
                    val rows = buildList {
                        while (cursor.moveToNext()) add(cursor.getLong(0) to cursor.getDouble(1))
                    }
                    assertEquals("locs migrated from version $from", SAMPLE_LOCS, rows)
                    cursor.moveToFirst()
                    assertEquals(3.5f, cursor.getFloat(2), 0f)
                    assertEquals(1.25f, cursor.getFloat(3), 0f)
                    assertEquals("fused", cursor.getString(4))
                }
                if (from >= LABELS_VERSION) assertSeededLabelsAndMarks(db)
                if (from >= PINS_VERSION) assertSeededPins(db)
            }
        }
    }

    @Test
    fun everyRowOfEveryTableSurvivesAndNoOlderLocHasExtraInfo() {
        for (from in 1..DudeParkDatabase.VERSION) {
            val name = "all-rows-from-$from"
            val before = helper.createDatabase(name, from).use { db ->
                seeders.getValue(from)(db)
                if (from >= ESTIMATES_VERSION) db.execSQL("INSERT OR IGNORE INTO activity_estimate (id, time_millis, still) VALUES (1, 1000, 90)")
                if (from >= SNAPSHOT_VERSION) db.execSQL("INSERT OR IGNORE INTO settings_snapshot (id, json, savedAt) VALUES (1, '{}', 7)")
                rowsByTable(db)
            }

            helper.runMigrationsAndValidate(name, DudeParkDatabase.VERSION, true).use { db -> assertSameRows(from, before, rowsByTable(db)) }
        }
    }

    /** [after] the migration from version [from] holds the rows of [before]; a loc from before the column has a null `extra`. */
    private fun assertSameRows(from: Int, before: Map<String, Rows>, after: Map<String, Rows>) {
        for ((table, rows) in before) {
            val expected = if (table == "location_fix" && from < EXTRA_VERSION) rows.map { it + ("extra" to null) } else rows
            assertEquals("$table migrated from version $from", expected, after[table])
        }
    }

    /** The rows of each table the app made. */
    private fun rowsByTable(db: SupportSQLiteDatabase): Map<String, Rows> = TABLES
        .filter { table -> db.query("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = '$table'").use { it.moveToFirst() } }
        .associateWith { table ->
            db.query("SELECT * FROM $table ORDER BY rowid").use { cursor ->
                buildList {
                    while (cursor.moveToNext()) add(cursor.columnNames.indices.associate { cursor.columnNames[it] to cursor.getString(it) })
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
        helper.createDatabase("to-labels", 3).use { seedLocs(it) }

        helper.runMigrationsAndValidate("to-labels", DudeParkDatabase.VERSION, true).use { db ->
            seedLabelsAndMarks(db)
            assertSeededLabelsAndMarks(db)
        }
    }

    @Test
    fun aVersion4DatabaseKeepsEverythingAndGetsAnEmptyPinsTable() {
        helper.createDatabase("to-pins", 4).use { seedLocsLabelsAndMarks(it) }

        helper.runMigrationsAndValidate("to-pins", DudeParkDatabase.VERSION, true).use { db ->
            assertSeededLabelsAndMarks(db)
            seedPins(db)
            assertSeededPins(db)
        }
    }

    @Test
    fun settingsSnapshotTableExistsAndIsEmptyAfterMigratingFromVersion2() {
        helper.createDatabase("to-settings-snapshot", 2).use { seedLocs(it) }

        helper.runMigrationsAndValidate("to-settings-snapshot", DudeParkDatabase.VERSION, true).use { db ->
            db.query("SELECT COUNT(*) FROM settings_snapshot").use {
                assertTrue(it.moveToFirst())
                assertEquals(0, it.getInt(0))
            }
            db.query("SELECT COUNT(*) FROM location_fix").use {
                assertTrue(it.moveToFirst())
                assertEquals(SAMPLE_LOCS.size, it.getInt(0))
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

    private fun assertSeededPins(db: SupportSQLiteDatabase) {
        db.query("SELECT time_millis, lat, lon, transport, created_millis, removed_millis, removed_by FROM park_pins ORDER BY time_millis").use {
            assertEquals(2, it.count)
            assertTrue(it.moveToFirst())
            assertEquals(listOf("1000", "52.5", "4.5", "BICYCLE", "5", null, null), List(7, it::getString))
            assertTrue(it.moveToNext())
            assertEquals(listOf("2000", "52.6", "4.5", "VEHICLE", "5", "9", "USER"), List(7, it::getString))
        }
    }

    private companion object {
        /** The version that added the labels and parking marks. */
        const val LABELS_VERSION = 4

        /** The version that added the park pins. */
        const val PINS_VERSION = 5

        /** The versions that added the activity estimates, the settings snapshot and the extra info of a loc. */
        const val ESTIMATES_VERSION = 2
        const val SNAPSHOT_VERSION = 3
        const val EXTRA_VERSION = 6

        const val SAMPLE_EXTRA = """{"speedAccuracy":0.5,"of a newer app":1}"""

        val TABLES = listOf("location_fix", "activity_estimate", "settings_snapshot", "labels", "parking_marks", "park_pins")

        val SAMPLE_LOCS = listOf(1_767_225_600_000L to 52.1, 1_767_225_660_000L to 52.2, 1_767_225_720_000L to 52.3)
    }
}

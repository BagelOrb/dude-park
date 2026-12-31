package com.bagelorb.dudepark.core.database

import android.database.Cursor
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import com.bagelorb.dudepark.core.testing.TestKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The rows of one table, each as column name to text. */
private typealias Rows = List<Map<String, String?>>

/**
 * Every exported database version is created with sample rows and migrated to the newest version.
 * When the version is raised, add a seeder for the new version to [seeders]; the loop covers the rest.
 */
@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Database::class)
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
        7 to ::seedEverythingWithVehicles,
        8 to ::seedEverythingWithCorrections,
        9 to ::seedEverythingWithDetails,
        10 to ::seedEverythingWithAGuessedVehicle,
        11 to ::seedEverythingWithAClassCorrection,
        12 to ::seedEverythingWithAPinSetByHand,
        13 to ::seedEverythingWithANumberPlate,
        14 to ::seedEverythingWithAccuracies,
        15 to ::seedEverythingWithASaidTrip,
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

    /** Version 7 rows: those of before, and a vehicle with a picture that one of the pins is of. */
    private fun seedEverythingWithVehicles(db: SupportSQLiteDatabase) {
        seedEverythingWithExtra(db)
        db.execSQL("INSERT INTO vehicles (id, transport, created_millis, name, icon, color, picture) VALUES (3, 'VEHICLE', 5, 'Volvo', 'van', 'red', x'01FF')")
        db.execSQL("UPDATE park_pins SET vehicle_id = 3 WHERE transport = 'VEHICLE'")
    }

    /** Version 8 rows: those of before, and a pin that the user said a trip didn't take. */
    private fun seedEverythingWithCorrections(db: SupportSQLiteDatabase) {
        seedEverythingWithVehicles(db)
        db.execSQL("UPDATE park_pins SET kept_millis = 1500, said_millis = 1600 WHERE transport = 'BICYCLE'")
    }

    /** Version 9 rows: those of before, and the exact place, the note and the photo of a parking. */
    private fun seedEverythingWithDetails(db: SupportSQLiteDatabase) {
        seedEverythingWithCorrections(db)
        db.execSQL("UPDATE park_pins SET moved_lat = 52.7, moved_lon = 4.7, note = 'row C' WHERE transport = 'BICYCLE'")
        db.execSQL("INSERT INTO spot_photos (kind, spot_id, photo) VALUES ('PIN', 1, x'FFD8')")
    }

    /** Version 10 rows: those of before, and a vehicle that the user has said nothing about. */
    private fun seedEverythingWithAGuessedVehicle(db: SupportSQLiteDatabase) {
        seedEverythingWithDetails(db)
        db.execSQL("INSERT INTO vehicles (id, transport, created_millis, is_known) VALUES (4, 'BICYCLE', 6, 0)")
        db.execSQL("UPDATE park_pins SET vehicle_id = 4 WHERE transport = 'BICYCLE'")
    }

    /** Version 11 rows: those of before, and a class correction. */
    private fun seedEverythingWithAClassCorrection(db: SupportSQLiteDatabase) {
        seedEverythingWithAGuessedVehicle(db)
        db.execSQL("INSERT INTO class_corrections (start_millis, end_millis, activity_class, created_millis) VALUES (1000, 61000, 'VEHICLE', 7)")
    }

    /** Version 12 rows: those of before, and a pin that the user set. */
    private fun seedEverythingWithAPinSetByHand(db: SupportSQLiteDatabase) {
        seedEverythingWithAClassCorrection(db)
        db.execSQL("UPDATE park_pins SET set_by_hand = 1, said_millis = 1000 WHERE transport = 'BICYCLE'")
    }

    /** Version 13 rows: those of before, and the number plate of a vehicle. */
    private fun seedEverythingWithANumberPlate(db: SupportSQLiteDatabase) {
        seedEverythingWithAPinSetByHand(db)
        db.execSQL("UPDATE vehicles SET plate = 'AB-123-C' WHERE name = 'Volvo'")
    }

    /** Version 14 rows: those of before, and how accurate each place is. */
    private fun seedEverythingWithAccuracies(db: SupportSQLiteDatabase) {
        seedEverythingWithANumberPlate(db)
        db.execSQL("UPDATE park_pins SET accuracy_meters = 12.5, moved_accuracy_meters = 4 WHERE transport = 'BICYCLE'")
        db.execSQL("UPDATE parking_marks SET accuracy_meters = 8")
    }

    /** Version 15 rows: those of before, and a pin of which the user said what the trip was with. */
    private fun seedEverythingWithASaidTrip(db: SupportSQLiteDatabase) {
        seedEverythingWithAccuracies(db)
        db.execSQL("UPDATE park_pins SET trip_said_millis = 1700 WHERE transport = 'BICYCLE'")
    }

    @Test
    fun whatWasParkedAtTheTimeOfALocGetsItsAccuracyAndTheRestStaysUnknown() {
        val time = SAMPLE_LOCS.first().first
        helper.createDatabase("accuracies", 13).use { db ->
            seedEverythingWithAPinSetByHand(db) // none at the time of a loc
            db.execSQL("INSERT INTO park_pins (time_millis, lat, lon, transport, created_millis) VALUES ($time, 52.1, 4.5, 'VEHICLE', 5)")
            db.execSQL("INSERT INTO parking_marks (time_millis, lat, lon, created_millis) VALUES ($time, 52.1, 4.5, 5), ($time, 52.1001, 4.5, 5)")
        }

        helper.runMigrationsAndValidate("accuracies", DudeParkDatabase.VERSION, true).use { db ->
            val rows = rowsByTable(db)
            assertEquals(listOf(null, null, "3.5"), rows.getValue("park_pins").map { it["accuracy_meters"] })
            assertEquals("the last was moved", listOf(null, "3.5", null), rows.getValue("parking_marks").map { it["accuracy_meters"] })
        }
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

    /** [after] the migration from version [from] holds the rows of [before]; what is from before a column has null in it, but any vehicle was tracked and no pin was set. */
    private fun assertSameRows(from: Int, before: Map<String, Rows>, after: Map<String, Rows>) {
        for ((table, rows) in before) {
            val expected = when {
                table == "location_fix" && from < EXTRA_VERSION -> rows.map { it + ("extra" to null) }
                table == "park_pins" -> rows.map { row -> PIN_COLUMNS_SINCE.filterKeys { from < it }.values.flatten().fold(row) { all, column -> all + (column to null) } }
                    .map { row -> if (from < SET_BY_HAND_VERSION) row + ("set_by_hand" to "0") else row }
                table == "parking_marks" && from < ACCURACY_VERSION -> rows.map { it + ("accuracy_meters" to null) }
                table == "vehicles" -> rows.map { row -> if (from < KNOWN_VERSION) row + ("is_known" to "1") else row }
                    .map { row -> if (from < PLATE_VERSION) row + ("plate" to null) else row }
                else -> rows
            }
            assertEquals("$table migrated from version $from", expected, after[table])
        }
    }

    private fun textAt(cursor: Cursor, column: Int): String? =
        if (cursor.getType(column) == Cursor.FIELD_TYPE_BLOB) cursor.getBlob(column).contentToString() else cursor.getString(column)

    /** The rows of each table the app made. */
    private fun rowsByTable(db: SupportSQLiteDatabase): Map<String, Rows> = TABLES
        .filter { table -> db.query("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = '$table'").use { it.moveToFirst() } }
        .associateWith { table ->
            db.query("SELECT * FROM $table ORDER BY rowid").use { cursor ->
                buildList {
                    while (cursor.moveToNext()) add(cursor.columnNames.indices.associate { cursor.columnNames[it] to textAt(cursor, it) })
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
        const val SET_BY_HAND_VERSION = 12
        const val ACCURACY_VERSION = 14

        /** The version that added the labels and parking marks. */
        const val LABELS_VERSION = 4

        /** The version that added the park pins. */
        const val PINS_VERSION = 5

        /** The versions that added the activity estimates, the settings snapshot and the extra info of a loc. */
        const val ESTIMATES_VERSION = 2
        const val SNAPSHOT_VERSION = 3
        const val EXTRA_VERSION = 6

        /** The version that added vehicles that the user has said nothing about. */
        const val KNOWN_VERSION = 10

        /** The version that added the number plate of a vehicle. */
        const val PLATE_VERSION = 13

        /** The columns that `park_pins` got in each version. */
        val PIN_COLUMNS_SINCE = mapOf(
            7 to listOf("vehicle_id"), 8 to listOf("kept_millis", "said_millis"), 9 to listOf("moved_lat", "moved_lon", "note"),
            14 to listOf("accuracy_meters", "moved_accuracy_meters"), 15 to listOf("trip_said_millis"),
        )

        const val SAMPLE_EXTRA = """{"speedAccuracy":0.5,"of a newer app":1}"""

        val TABLES = listOf("location_fix", "activity_estimate", "settings_snapshot", "labels", "parking_marks", "park_pins", "vehicles")

        val SAMPLE_LOCS = listOf(1_767_225_600_000L to 52.1, 1_767_225_660_000L to 52.2, 1_767_225_720_000L to 52.3)
    }
}

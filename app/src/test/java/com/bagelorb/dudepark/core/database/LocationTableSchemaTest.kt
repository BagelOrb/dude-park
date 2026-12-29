package com.bagelorb.dudepark.core.database

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.testing.TestKind
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The names under which installed apps hold the location log. They must survive any renaming in the code. */
@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Database::class)
class LocationTableSchemaTest {
    private val database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), DudeParkDatabase::class.java).build()

    @After
    fun close() = database.close()

    private fun names(sql: String): List<String> = database.openHelper.writableDatabase.query(sql).use { cursor ->
        val column = cursor.getColumnIndexOrThrow("name")
        generateSequence { if (cursor.moveToNext()) cursor.getString(column) else null }.toList()
    }

    @Test
    fun theLocationLogIsTheTableLocationFix() {
        assertEquals(listOf("location_fix"), names("SELECT name FROM sqlite_master WHERE type = 'table' AND name LIKE 'location%'"))
    }

    @Test
    fun theColumnsOfTheLocationLogKeepTheirNames() {
        assertEquals(
            listOf("id", "latitude", "longitude", "accuracy_meters", "altitude_meters", "speed_mps", "bearing_degrees", "time_millis", "provider", "extra"),
            names("PRAGMA table_info(location_fix)"),
        )
    }

    @Test
    fun theIndexOfTheLocationLogKeepsItsName() {
        assertEquals(listOf("index_location_fix_time_millis"), names("PRAGMA index_list(location_fix)"))
    }
}

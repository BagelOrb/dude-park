package com.bagelorb.dudepark.app

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.database.SettingsSnapshotEntity
import com.bagelorb.dudepark.core.export.RoomImportStore
import com.bagelorb.dudepark.core.settings.SettingKeys
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** App start: the container is built and nothing else happens (Settings is never opened). */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class) // the real one would build a second container on the same files
class AppContainerSettingsMirrorTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun mirrorRow(): String? {
        val file = context.getDatabasePath(DudeParkDatabase.FILE_NAME)
        repeat(100) {
            if (file.exists()) {
                try {
                    SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                        db.rawQuery("SELECT json FROM settings_snapshot WHERE id = 1", null).use { c -> if (c.moveToFirst()) return c.getString(0) }
                    }
                } catch (expected: SQLiteException) {
                    // the table is not there yet
                }
            }
            Thread.sleep(50)
        }
        return null
    }

    @Test
    fun theMirrorRowIsWrittenAtAppStartWithoutOpeningSettings() {
        AppContainer(context)

        assertEquals("""{"version":1,"values":{}}""", mirrorRow())
    }

    @Test
    fun theImportedDatabaseIsNotCreatedOrMirrored() {
        AppContainer(context)
        mirrorRow()

        assertFalse(File(context.getDatabasePath(RoomImportStore.FILE_NAME).path).exists())
    }

    @Test
    fun aDamagedSettingsFileIsSetAsideAndTheSettingsComeFromTheCopy() {
        val copy = """{"version":1,"values":{"tracking.fixIntervalSeconds":120}}"""
        val database = Room.databaseBuilder(context, DudeParkDatabase::class.java, DudeParkDatabase.FILE_NAME).build()
        runBlocking { database.settingsSnapshotDao().upsert(SettingsSnapshotEntity(json = copy, savedAt = 1)) }
        database.close()
        val file = File(context.filesDir, "settings.json")
        file.writeText("damaged")

        val settings = AppContainer(context).settingsRepository.settings.value

        assertEquals(120, settings[SettingKeys.LOC_INTERVAL_SECONDS])
        assertEquals(copy, file.readText())
        assertEquals("damaged", File(context.filesDir, "settings.json.unreadable").readText())
        assertEquals(copy, mirrorRow())
    }
}

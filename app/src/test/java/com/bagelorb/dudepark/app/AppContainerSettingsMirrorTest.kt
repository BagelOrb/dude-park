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
import com.bagelorb.dudepark.core.settings.set
import com.bagelorb.dudepark.core.testing.TestKind
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** App start: the container is built and nothing else happens (Settings is never opened). */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class) // the real one would build a second container on the same files
@Category(TestKind.Database::class)
class AppContainerSettingsMirrorTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    /** The row once it is there (and is [expected], if given), or what it holds after some seconds. */
    private fun mirrorRow(expected: String? = null): String? {
        var row: String? = null
        val file = context.getDatabasePath(DudeParkDatabase.FILE_NAME)
        repeat(100) {
            if (file.exists()) {
                try {
                    SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                        db.rawQuery("SELECT json FROM settings_snapshot WHERE id = 1", null).use { c -> if (c.moveToFirst()) row = c.getString(0) }
                    }
                } catch (expected: SQLiteException) {
                    // the table is not there yet
                }
                if (row != null && (expected == null || row == expected)) return row
            }
            Thread.sleep(50)
        }
        return row
    }

    @Test
    fun theMirrorRowIsWrittenAtAppStartWithoutOpeningSettings() {
        AppContainer(context)

        assertEquals("""{"version":2,"values":{}}""", mirrorRow())
    }

    @Test
    fun theImportedDatabaseIsNotCreatedOrMirrored() {
        AppContainer(context)
        mirrorRow()

        assertFalse(File(context.getDatabasePath(RoomImportStore.FILE_NAME).path).exists())
    }

    @Test
    fun aDamagedSettingsFileIsSetAsideAndTheSettingsComeFromTheCopy() {
        val copy = """{"version":2,"values":{"tracking.fixIntervalSeconds":120}}"""
        val database = Room.databaseBuilder(context, DudeParkDatabase::class.java, DudeParkDatabase.FILE_NAME).build()
        runBlocking { database.settingsSnapshotDao().upsert(SettingsSnapshotEntity(json = copy, savedAt = 1)) }
        database.close()
        val file = File(context.filesDir, "settings.json")
        file.writeText("damaged")

        val repository = AppContainer(context).settingsRepository

        assertEquals(120, repository.settings.value[SettingKeys.LOC_INTERVAL_SECONDS])
        assertEquals(copy, file.readText())
        assertEquals("damaged", File(context.filesDir, "settings.json.unreadable").readText())
        repository.set(SettingKeys.LOC_INTERVAL_SECONDS, 300)
        val changed = """{"version":2,"values":{"tracking.fixIntervalSeconds":300}}"""
        assertEquals(changed, mirrorRow(changed))
    }
}

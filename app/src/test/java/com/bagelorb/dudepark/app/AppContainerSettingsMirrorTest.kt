package com.bagelorb.dudepark.app

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.export.RoomImportStore
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** App start: the container is built and nothing else happens (Settings is never opened). */
@RunWith(RobolectricTestRunner::class)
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
}

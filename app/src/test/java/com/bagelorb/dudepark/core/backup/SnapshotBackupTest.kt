package com.bagelorb.dudepark.core.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.database.RoomSettingsMirror
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.TestKind
import java.io.File
import java.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Database::class)
class SnapshotBackupTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val cacheFile = File(context.cacheDir, "snapshot-backup-test.db")

    private fun withBackup(target: BackupTarget, beforeSnapshot: suspend (DudeParkDatabase) -> Unit = {}, block: suspend (SnapshotBackup) -> Unit) {
        val db = Room.inMemoryDatabaseBuilder(context, DudeParkDatabase::class.java).allowMainThreadQueries().build()
        try {
            runBlocking { block(SnapshotBackup(DatabaseSnapshot(db, cacheFile, TestClock()), target, Dispatchers.Unconfined) { beforeSnapshot(db) }) }
        } finally {
            db.close()
        }
    }

    @Test
    fun theTargetGetsTheSnapshotAndTheCacheFileIsDeletedAfterwards() {
        var size = 0L
        withBackup({ written ->
            size = written.file.length()
            true
        }) { it.backUp(BackupKind.FULL) }

        assertEquals(true, size > 0)
        assertFalse(cacheFile.exists())
    }

    @Test
    fun theCacheFileIsDeletedWhenTheTargetFails() {
        withBackup({ throw java.io.IOException("no space") }) {
            assertThrows(java.io.IOException::class.java) { runBlocking { it.backUp(BackupKind.FULL) } }
        }

        assertFalse(cacheFile.exists())
    }

    @Test
    fun theSettingsAreInTheSnapshotWhenTheyWereSyncedJustBefore() {
        // Settings was never opened: only the sync that runs before the snapshot puts the row in the backup.
        var rowInSnapshot: String? = null
        val target = BackupTarget { written ->
            SQLiteDatabase.openDatabase(written.file.path, null, SQLiteDatabase.OPEN_READONLY).use {
                it.rawQuery("SELECT json FROM settings_snapshot WHERE id = 1", null).use { c -> rowInSnapshot = if (c.moveToFirst()) c.getString(0) else null }
            }
            true
        }
        val beforeSnapshot: suspend (DudeParkDatabase) -> Unit = { db ->
            val mirror = RoomSettingsMirror(db.settingsSnapshotDao(), Clock.systemUTC(), CoroutineScope(Dispatchers.Unconfined)) { }
            mirror.write("""{"version":2,"values":{}}""")
            mirror.flush()
        }

        withBackup(target, beforeSnapshot) { it.backUp(BackupKind.FULL) }

        assertEquals("""{"version":2,"values":{}}""", rowInSnapshot)
    }

    @Test
    fun theSyncRunsBeforeTheSnapshotIsTaken() {
        val order = mutableListOf<String>()

        withBackup({ order.add("target") }, { order += "sync" }) { it.backUp(BackupKind.FULL) }

        assertEquals(listOf("sync", "target"), order)
    }
}

package com.bagelorb.dudepark.core.backup

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SnapshotBackupTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val cacheFile = File(context.cacheDir, "snapshot-backup-test.db")

    private fun withBackup(target: BackupTarget, block: suspend (SnapshotBackup) -> Unit) {
        val db = Room.inMemoryDatabaseBuilder(context, DudeParkDatabase::class.java).allowMainThreadQueries().build()
        try {
            runBlocking { block(SnapshotBackup(DatabaseSnapshot(db, cacheFile), target, Dispatchers.Unconfined)) }
        } finally {
            db.close()
        }
    }

    @Test
    fun theTargetGetsTheSnapshotAndTheCacheFileIsDeletedAfterwards() {
        var size = 0L
        withBackup({ size = it.length() }) { it.backUp() }

        assertEquals(true, size > 0)
        assertFalse(cacheFile.exists())
    }

    @Test
    fun theCacheFileIsDeletedWhenTheTargetFails() {
        withBackup({ throw java.io.IOException("no space") }) {
            assertThrows(java.io.IOException::class.java) { runBlocking { it.backUp() } }
        }

        assertFalse(cacheFile.exists())
    }
}

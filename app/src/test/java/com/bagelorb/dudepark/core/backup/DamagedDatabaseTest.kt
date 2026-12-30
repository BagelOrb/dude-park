package com.bagelorb.dudepark.core.backup

import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.data.RoomLocRepository
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.database.LabelEntity
import com.bagelorb.dudepark.core.database.SetAsideOpenHelperFactory
import com.bagelorb.dudepark.core.testing.FakeBackupEntries
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.testBackupRestorer
import java.io.File
import java.time.Duration
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A database that gets damaged, with everything there is to lose nothing by it: only the `MediaStore` is made up. */
@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Database::class)
class DamagedDatabaseTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val file = context.getDatabasePath("damaged-with-backup.db")
    private val clock = TestClock()
    private val entries = FakeBackupEntries()
    private val state = SharedPreferencesBackupState.of(context)

    /** Runs [block] on the database as after a start of the app. */
    private fun <T> inApp(block: suspend (DudeParkDatabase) -> T): T {
        val database = Room.databaseBuilder(context, DudeParkDatabase::class.java, file.name)
            .openHelperFactory(SetAsideOpenHelperFactory(state::onDamaged, onClosing = {}, onUnusable = {}) { }).build()
        return runBlocking { block(database) }.also { database.close() }
    }

    private suspend fun record(database: DudeParkDatabase, locs: Int, kind: BackupKind = BackupKind.FULL) {
        val target = MediaStoreBackupTarget(entries, state, { ZoneOffset.UTC }) { BackupKeeping(days = 3, muchLessPercent = 50) }
        repeat(locs) {
            clock.advance(Duration.ofMinutes(1))
            RoomLocRepository(database.locDao()).save(aLoc(time = clock.instant()))
        }
        SnapshotBackup(DatabaseSnapshot(database, File(context.cacheDir, "damaged-snapshot.db"), clock), target, Dispatchers.Unconfined) { }.backUp(kind)
    }

    @Test
    fun theFileAndTheLastGoodCopyStayAndRestoringBringsTheDataBack() {
        inApp { record(it, locs = 20) }
        val goodCopy = state.copies(BackupKind.FULL).single()
        val damaged = file.readBytes().also { it.fill(7, 0, 200) }
        file.writeBytes(damaged)

        // Days of recording go by before the user looks.
        repeat(6) {
            clock.advance(Duration.ofDays(1))
            inApp { record(it, locs = 1) }
        }

        assertArrayEquals(damaged, File(file.path + ".corrupt").readBytes())
        assertEquals(goodCopy, state.damage.value?.lastCopy)
        inApp { database ->
            val restorer = testBackupRestorer(
                context, database, { uri -> entries.contents.getValue(uri).toByteArray().inputStream() }, File(context.cacheDir, "damaged-restore"),
                onRestored = state::onRestored,
            )
            val result = restorer.restore(goodCopy.uri) as RestoreResult.Restored
            assertEquals(20, result.locsAdded)
            assertEquals(26, database.locDao().getAll().size)
        }
        assertNull(state.damage.value)

        // And the backups go on as usual, without touching the copy from before the damage.
        repeat(6) {
            clock.advance(Duration.ofDays(1))
            inApp { record(it, locs = 1) }
        }
        assertEquals(4, entries.contents.size)
        assertTrue(goodCopy.uri in entries.contents)
    }

    @Test
    fun aBackupThatRunsIntoTheDamageLeavesTheGoodCopyAndSetsTheDatabaseAside() {
        inApp { record(it, locs = 3_000) }
        val goodCopy = state.copies(BackupKind.FULL).single()
        file.writeBytes(file.readBytes().also { it.fill(7, it.size / 2, it.size) })

        assertThrows(SQLiteException::class.java) { inApp { record(it, locs = 0) } }

        assertEquals(setOf(goodCopy.uri), entries.contents.keys)
        assertEquals(DatabaseDamage(listOf(goodCopy)), state.damage.value)
        assertTrue(File(file.path + ".corrupt").exists())
    }

    @Test
    fun aSmallBackupThatRunsIntoTheDamageLeavesTheCopiesAndSetsTheDatabaseAsideToo() {
        inApp { database ->
            database.labelDao().insertAll(List(3_000) { LabelEntity(0, it * 10L, it * 10L + 1, "CAR", null, 0, 0) })
            record(database, locs = 1)
            record(database, locs = 0, BackupKind.SMALL)
        }
        val goodCopies = state.copies(BackupKind.SMALL) + state.copies(BackupKind.FULL)
        file.writeBytes(file.readBytes().also { it.fill(7, it.size * 3 / 4, it.size) })

        assertThrows(SQLiteException::class.java) { inApp { record(it, locs = 0, BackupKind.SMALL) } }

        assertEquals(goodCopies.map { it.uri }.toSet(), entries.contents.keys)
        assertEquals(goodCopies.toSet(), state.damage.value?.copies?.toSet())
        assertTrue(File(file.path + ".corrupt").exists())
        assertEquals(emptyList<BackupCopy>(), state.copies(BackupKind.SMALL))
    }
}

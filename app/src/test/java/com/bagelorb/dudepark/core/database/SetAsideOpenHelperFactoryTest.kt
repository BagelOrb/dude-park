package com.bagelorb.dudepark.core.database

import android.content.Context
import android.database.sqlite.SQLiteDatabaseCorruptException
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.data.RoomLocRepository
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import java.io.File
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What becomes of a real database file that got damaged. */
@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Database::class)
class SetAsideOpenHelperFactoryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val file = context.getDatabasePath("damaged-test.db")

    private var timesDamaged = 0

    /** For each time the app was asked to start again: whether the damaged file was aside already. */
    private val restarts = mutableListOf<Boolean>()

    /** The open connection that a test looks at, and for each time that one was about to be closed for a restart whether it was open yet. */
    private var inUse: SupportSQLiteDatabase? = null
    private val openAtClosing = mutableListOf<Boolean?>()

    private val factory = SetAsideOpenHelperFactory(
        onDamaged = { timesDamaged++ },
        onClosing = { openAtClosing += inUse?.isOpen },
        onUnusable = { restarts += aside().exists() && !file.exists() },
    ) { }

    private fun open() = Room.databaseBuilder(context, DudeParkDatabase::class.java, file.name)
        .openHelperFactory(factory).build()

    private fun aside(suffix: String = "") = File(file.path + ".corrupt" + suffix)

    private suspend fun DudeParkDatabase.save(minutes: Iterable<Int>) =
        minutes.forEach { RoomLocRepository(locDao()).save(aLoc(time = Instant.parse("2026-01-01T10:00:00Z").plusSeconds(60L * it))) }

    /** Writes a database with [locs] and closes it. */
    private fun write(locs: Int) = runBlocking {
        open().run {
            save(1..locs)
            close()
        }
    }

    /** Overwrites the bytes of the file from [from] on, and returns what it then holds. */
    private fun damage(from: Int, until: Int): ByteArray {
        val damaged = file.readBytes().also { it.fill(7, from, until) }
        file.writeBytes(damaged)
        return damaged
    }

    private fun countAfterReopening(): Int = runBlocking {
        val database = open()
        database.locDao().getAll().size.also { database.close() }
    }

    @Test
    fun aDatabaseThatCannotBeOpenedIsKeptAsItIsAndAnEmptyOneBegins() {
        write(locs = 3)
        val damaged = damage(0, 200)

        assertEquals(0, countAfterReopening())

        assertArrayEquals(damaged, aside().readBytes())
        assertEquals(1, timesDamaged)
        assertEquals("the new one works at once", emptyList<Boolean>(), restarts)
        assertEquals(emptyList<Boolean?>(), openAtClosing)
    }

    @Test
    fun aHealthyDatabaseIsLeftAlone() {
        write(locs = 3)

        assertEquals(3, countAfterReopening())

        assertFalse(aside().exists())
        assertEquals(0, timesDamaged)
    }

    @Test
    fun aDamagedOneNeverReplacesAnEarlierOne() {
        write(locs = 3)
        val first = damage(0, 200)
        write(locs = 1)
        val second = damage(0, 100)

        assertEquals(0, countAfterReopening())

        assertArrayEquals(first, aside().readBytes())
        assertArrayEquals(second, aside("2").readBytes())
    }

    @Test
    fun damageFoundWhileInUseIsSetAsideWithItsNewestRows() = runBlocking {
        write(locs = 3_000)
        damage(file.length().toInt() / 2, file.length().toInt())
        val database = open()
        database.settingsSnapshotDao().upsert(SettingsSnapshotEntity(json = "newest", savedAt = 1))
        inUse = database.openHelper.writableDatabase
        val newestRows = File(file.path + "-wal").readBytes()
        assertTrue(newestRows.isNotEmpty())

        // Several at once, as the screens do.
        val failures = List(4) { async(Dispatchers.IO) { runCatching { database.locDao().getAll() }.exceptionOrNull() } }.awaitAll()

        assertTrue("$failures", failures.any { it is SQLiteDatabaseCorruptException })
        assertArrayEquals(newestRows, aside("-wal").readBytes())
        assertTrue(aside().exists())
        assertFalse(aside("2").exists())
        assertEquals(1, timesDamaged)
        assertEquals(listOf(true), restarts)
        assertEquals("whoever fails for the closing can know why", listOf<Boolean?>(true), openAtClosing)
        database.close()

        // Room can't go on with a closed database, so the app starts again, and what it saves from then on stays.
        write(locs = 2)
        assertEquals(2, countAfterReopening())
        assertArrayEquals(newestRows, aside("-wal").readBytes())
    }

    @Test
    fun aNewestRowsFileThatIsTakenIsNotOverwritten() {
        write(locs = 3)
        val damaged = damage(0, 200)
        aside("-wal").writeText("of an earlier one")

        countAfterReopening()

        assertEquals("of an earlier one", aside("-wal").readText())
        assertArrayEquals(damaged, aside("2").readBytes())
    }
}

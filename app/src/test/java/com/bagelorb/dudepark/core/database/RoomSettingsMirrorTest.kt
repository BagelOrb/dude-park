package com.bagelorb.dudepark.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.testing.TestKind
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The serial, conflated writer of the `settings_snapshot` row, on a real in-memory database. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Database::class)
class RoomSettingsMirrorTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: DudeParkDatabase
    private val logged = mutableListOf<String>()
    private var now = Instant.parse("2026-12-21T10:00:00Z")
    private val clock = object : Clock() {
        override fun getZone() = ZoneOffset.UTC
        override fun withZone(zone: java.time.ZoneId?) = this
        override fun instant(): Instant = now
    }

    /** Counts upserts and can hold one back until released. */
    private class SpyDao(private val real: SettingsSnapshotDao) : SettingsSnapshotDao {
        val upserts = mutableListOf<String>()
        var gate: CompletableDeferred<Unit>? = null
        var failing = false

        override suspend fun upsert(entity: SettingsSnapshotEntity) {
            gate?.also { gate = null }?.await()
            if (failing) error("disk full")
            upserts += entity.json
            real.upsert(entity)
        }

        override suspend fun get() = real.get()
    }

    private lateinit var dao: SpyDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, DudeParkDatabase::class.java).allowMainThreadQueries().build()
        dao = SpyDao(db.settingsSnapshotDao())
    }

    @After
    fun tearDown() = db.close()

    private fun mirror(scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)) =
        RoomSettingsMirror(dao, clock, scope) { logged += it }

    @Test
    fun theTextAndTheTimeAreWrittenAsTheOneRow() = runBlocking {
        val mirror = mirror()

        mirror.write("""{"version":2,"values":{}}""")
        mirror.flush()

        val row = db.settingsSnapshotDao().get()
        assertEquals(1, row?.id)
        assertEquals("""{"version":2,"values":{}}""", row?.json)
        assertEquals(now.toEpochMilli(), row?.savedAt)
    }

    @Test
    fun nothingIsWrittenUntilSomethingIsHandedOver() = runBlocking {
        mirror().flush()

        assertNull(db.settingsSnapshotDao().get())
    }

    @Test
    fun aBurstOfWritesIsConflatedToTheLatestText() = runBlocking {
        val scope = TestScope(StandardTestDispatcher()) // nothing runs until flush() or the scheduler is advanced
        val mirror = mirror(scope)

        mirror.write("a")
        mirror.write("b")
        mirror.write("c")
        mirror.flush()

        assertEquals(listOf("c"), dao.upserts)
        assertEquals("c", db.settingsSnapshotDao().get()?.json)
    }

    @Test
    fun aWriteThatIsSlowNeverLandsAfterANewerOne() = runBlocking {
        val mirror = mirror()
        dao.gate = CompletableDeferred()
        val gate = dao.gate
        mirror.write("a") // starts, then waits in the DAO
        mirror.write("b") // handed over while "a" is being written

        gate?.complete(Unit)
        mirror.flush()

        assertEquals(listOf("a", "b"), dao.upserts)
        assertEquals("b", db.settingsSnapshotDao().get()?.json)
    }

    @Test
    fun aFailingWriteIsLoggedAndTheNextWriteRepairsIt() = runBlocking {
        val mirror = mirror()
        dao.failing = true

        mirror.write("a")
        mirror.flush()
        assertTrue(logged.single().contains("disk full"))
        assertNull(db.settingsSnapshotDao().get())

        dao.failing = false
        mirror.write("a")
        mirror.flush()
        assertEquals("a", db.settingsSnapshotDao().get()?.json)
    }

    @Test
    fun writingTheSameTextAgainKeepsTheTimeItWasSaved() = runBlocking {
        val mirror = mirror()
        mirror.write("a")
        mirror.flush()
        val first = now.toEpochMilli()
        now = now.plusSeconds(3600)

        mirror.write("a")
        mirror.flush()
        assertEquals(first, db.settingsSnapshotDao().get()?.savedAt)

        mirror.write("b")
        mirror.flush()
        assertEquals(now.toEpochMilli(), db.settingsSnapshotDao().get()?.savedAt)
    }

    @Test
    fun theCopyReadIsTheTextOfTheRow() = runBlocking {
        val mirror = mirror()
        assertNull(mirror.read())

        mirror.write("text")
        mirror.flush()

        assertEquals("text", mirror.read())
    }
}

package com.bagelorb.dudepark.core.export

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.core.model.LocationFix
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.testing.aFix
import java.io.File
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The real store: a Room database file `imported.db`, written as `imported.db.tmp` first and renamed when complete. */
@RunWith(RobolectricTestRunner::class)
class RoomImportStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var store: RoomImportStore
    private lateinit var directory: File
    private val opened = mutableListOf<ImportedLog>()

    @Before
    fun setUp() {
        directory = folder.newFolder("databases")
        store = RoomImportStore(ApplicationProvider.getApplicationContext<Context>(), directory)
    }

    @After
    fun tearDown() = opened.forEach { it.close() }

    private suspend fun import(fixes: List<LocationFix>, estimates: List<ActivityEstimate> = emptyList(), labels: List<Label> = emptyList(), marks: List<ParkingMark> = emptyList()) =
        store.import(fixes, estimates, labels, marks).also { opened += it }

    private fun fixes(count: Int, firstLatitude: Double = 10.0) = List(count) { aFix(latitude = firstLatitude + it, time = Instant.ofEpochSecond(1_000L + it)) }

    private val imported get() = File(directory, "imported.db")
    private val temp get() = File(directory, "imported.db.tmp")

    @Test
    fun theImportedLabelsAndParkingMarksAreReadableThroughTheLog() = runTest {
        val label = Label(0, 1_000_000, 1_060_000, LabelClass.BICYCLE, "n", 5, 6)
        val mark = ParkingMark(0, 1_030_000, 52.5, 4.5, "p", 7)

        val log = import(emptyList(), labels = listOf(label), marks = listOf(mark))

        assertEquals(listOf(label.copy(id = 1)), log.labels.observeBetween(TimeWindow(null, null)).first())
        assertEquals(listOf(mark.copy(id = 1)), log.parkingMarks.observeBetween(TimeWindow(null, null)).first())
    }

    @Test
    fun theImportedRowsAreReadableThroughTheLog() = runTest {
        val estimate = ActivityEstimate(Instant.ofEpochSecond(1_000), mapOf(ActivityType.STILL to 90))

        val log = import(fixes(3), listOf(estimate))

        assertEquals(fixes(3), log.fixes.observeAll().first())
        assertEquals(listOf(estimate), log.estimates.observeAll().first())
    }

    @Test
    fun aMoreThanOneChunkImportKeepsEveryRow() = runTest {
        assertEquals(2500, import(fixes(2500)).fixes.observeCount().first())
    }

    @Test
    fun afterAnImportThereIsAnImportedDbAndNoTempFile() = runTest {
        import(fixes(1))

        assertTrue(imported.isFile)
        assertFalse(temp.exists())
        assertFalse(File(directory, "imported.db.tmp-journal").exists())
    }

    @Test
    fun theImportedFileIsADudeParkDatabaseOfTheCurrentVersion() = runTest {
        import(fixes(1)).close()

        val version = SQLiteDatabase.openDatabase(imported.path, null, SQLiteDatabase.OPEN_READONLY).use { it.version }

        assertEquals(DudeParkDatabase.VERSION, version)
    }

    @Test
    fun aSecondImportReplacesTheFirst() = runTest {
        import(fixes(3))

        val second = import(fixes(2, firstLatitude = 50.0))

        assertEquals(listOf(50.0, 51.0), second.fixes.observeAll().first().map { it.latitude })
    }

    @Test
    fun aFailureHalfWayLeavesThePreviousImportUntouched() = runTest {
        val previous = import(fixes(3))
        previous.close() // so the file isn't held open while its bytes are compared
        val before = imported.readBytes()
        val failing = object : AbstractList<LocationFix>() {
            override val size = 2500
            override fun get(index: Int): LocationFix = if (index == 1700) throw IllegalStateException("boom") else aFix(latitude = 99.0)
        }

        val failure = runCatching { store.import(failing, emptyList(), emptyList(), emptyList()) }

        assertTrue(failure.exceptionOrNull() is IllegalStateException)
        assertArrayEquals(before, imported.readBytes())
        assertFalse(temp.exists())
        assertFalse(File(directory, "imported.db.tmp-journal").exists())
    }

    @Test
    fun thePreviousImportStillWorksAfterAFailedOne() = runTest {
        val previous = import(fixes(3))
        val failing = object : AbstractList<LocationFix>() {
            override val size = 5
            override fun get(index: Int): LocationFix = throw IllegalStateException("boom")
        }

        runCatching { store.import(failing, emptyList(), emptyList(), emptyList()) }

        assertEquals(3, previous.fixes.observeCount().first())
    }

    @Test
    fun aFailedFirstImportLeavesNoFile() = runTest {
        val failing = object : AbstractList<LocationFix>() {
            override val size = 5
            override fun get(index: Int): LocationFix = throw IllegalStateException("boom")
        }

        runCatching { store.import(failing, emptyList(), emptyList(), emptyList()) }

        assertFalse(imported.exists())
        assertFalse(temp.exists())
    }

    @Test
    fun aLeftOverTempFileFromACrashedImportIsReplacedNotReused() = runTest {
        temp.writeText("half a database")

        val log = import(fixes(2))

        assertEquals(2, log.fixes.observeCount().first())
    }

    @Test
    fun deleteFilesRemovesTheImportAndAnyTempFile() = runTest {
        import(fixes(1)).close()
        temp.writeText("leftover")

        store.deleteFiles()

        assertFalse(imported.exists())
        assertFalse(temp.exists())
    }
}

package com.bagelorb.dudepark.core.backup

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.data.RoomLocRepository
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.database.ParkPinEntity
import com.bagelorb.dudepark.core.database.ParkingMarkEntity
import com.bagelorb.dudepark.core.database.SpotPhotoEntity
import com.bagelorb.dudepark.core.database.VehicleEntity
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.testBackupRestorer
import java.io.File
import java.time.Duration
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * A phone makes a full copy one evening and a small one the next afternoon, after a trip and some edits. Then its app is removed, and both
 * are restored into an empty one, in either order.
 */
@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Database::class)
class RestoreOrderTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val clock = TestClock()
    private val files = mutableMapOf<String, File>()
    private val cacheDir = File(context.cacheDir, "restore-order")
    private val rowsFile = File(cacheDir.path + "-rows.txt")
    private lateinit var old: DudeParkDatabase
    private lateinit var live: DudeParkDatabase

    private fun database() = Room.inMemoryDatabaseBuilder(context, DudeParkDatabase::class.java).allowMainThreadQueries().build()

    @Before
    fun setUp() {
        rowsFile.delete()
        old = database()
        live = database()
    }

    @After
    fun tearDown() {
        old.close()
        live.close()
    }

    private fun copy(name: String, kind: BackupKind, isOfEarlierVersion: Boolean = false) {
        clock.advance(Duration.ofSeconds(10))
        val taken = checkNotNull(DatabaseSnapshot(old, File(context.cacheDir, "order.db"), clock).take(kind))
        files[name] = taken.file.copyTo(File(context.cacheDir, "order-$name.db"), overwrite = true)
        if (isOfEarlierVersion) {
            android.database.sqlite.SQLiteDatabase.openDatabase(files.getValue(name).path, null, 0).use { it.execSQL("DROP TABLE backup_copy") }
        }
    }

    /** Each time as after a restart of the app: only what is stored is known. */
    private fun restore(vararg names: String) = names.map { name ->
        runBlocking { testBackupRestorer(context, live, { uri -> files.getValue(uri).inputStream() }, cacheDir).restore(name) as RestoreResult.Restored }
    }

    private suspend fun recordALoc() = RoomLocRepository(old.locDao()).save(aLoc(time = clock.instant()))

    private fun pin(vehicle: Long, lat: Double) = ParkPinEntity(0, clock.millis(), lat, 4.0, "VEHICLE", clock.millis(), null, null, vehicle)

    /** The full copy is from before the trip, the small one from after it. */
    private fun twoDays(isFullOfEarlierVersion: Boolean = false) = runBlocking {
        val volvo = old.vehicleDao().insert(VehicleEntity(0, "VEHICLE", 1, "Volvo", null, null, null, true, null))
        old.parkPinDao().insertAll(listOf(pin(volvo, lat = 1.0)))
        old.spotPhotoDao().put(SpotPhotoEntity(SpotPhotoEntity.PIN, 1, byteArrayOf(1)))
        old.parkingMarkDao().insert(ParkingMarkEntity(0, 7, 1.0, 1.0, "old note", 7))
        recordALoc()
        copy("full", BackupKind.FULL, isFullOfEarlierVersion)

        clock.advance(Duration.ofHours(18))
        recordALoc()
        old.parkPinDao().remove(1, clock.millis(), "TRIP")
        old.parkPinDao().insertAll(listOf(pin(volvo, lat = 2.0)))
        old.pinDetailsDao().setNote(2, "level 3")
        old.spotPhotoDao().put(SpotPhotoEntity(SpotPhotoEntity.PIN, 1, byteArrayOf(2)))
        old.spotPhotoDao().put(SpotPhotoEntity(SpotPhotoEntity.PIN, 2, byteArrayOf(3)))
        old.vehicleDao().update(VehicleEntity(volvo, "VEHICLE", 1, "Old Volvo", null, null, null, true, "AB-12"))
        old.parkingMarkDao().update(ParkingMarkEntity(1, 7, 1.0, 1.5, "new note", 7))
        copy("small", BackupKind.SMALL)
    }

    /** Everything as it was when the small copy was made, and the one loc of the full copy. */
    private fun assertAllIsBack() = runBlocking {
        val pins = live.parkPinDao().getAll()
        val vehicle = live.vehicleDao().getAll().single()
        assertEquals("the car stands in one place, the last", listOf(2.0), pins.filter { it.removedMillis == null }.map { it.lat })
        assertEquals(listOf(1.0, 2.0), pins.map { it.lat })
        assertEquals(listOf(null, "level 3"), pins.map { it.note })
        assertEquals(listOf(vehicle.id, vehicle.id), pins.map { it.vehicleId })
        assertEquals("Old Volvo" to "AB-12", vehicle.name to vehicle.plate)
        assertEquals(listOf(2, 3), pins.map { live.spotPhotoDao().get(SpotPhotoEntity.PIN, it.id)?.single()?.toInt() })
        assertEquals(listOf("new note" to 1.5), live.parkingMarkDao().getAll().map { it.note to it.lon })
        assertEquals(1, live.locDao().getAll().size)
    }

    @Test
    fun theFullCopyFirst() {
        twoDays()
        val (full, small) = restore("full", "small")

        assertAllIsBack()
        assertEquals(listOf(true, false), listOf(full.holdsLog, small.holdsLog))
    }

    @Test
    fun theSmallCopyFirst() {
        twoDays()
        restore("small", "full")

        assertAllIsBack()
    }

    @Test
    fun eitherOfThemAgainChangesNothing() {
        twoDays()
        restore("full", "small", "full", "small", "small")

        assertAllIsBack()
    }

    @Test
    fun aFullCopyOfAnEarlierVersionFirst() {
        twoDays(isFullOfEarlierVersion = true)
        restore("full", "small")

        assertAllIsBack()
    }

    @Test
    fun aFullCopyOfAnEarlierVersionLast() {
        twoDays(isFullOfEarlierVersion = true)
        restore("small", "full")

        assertAllIsBack()
    }

    @Test
    fun onlyTheSmallCopyBringsBackAllButTheLocs() = runBlocking {
        twoDays()
        restore("small")

        assertEquals(listOf(2.0), live.parkPinDao().getAll().filter { it.removedMillis == null }.map { it.lat })
        assertEquals("Old Volvo", live.vehicleDao().getAll().single().name)
        assertEquals(0, live.locDao().getAll().size)
    }

    @Test
    fun whatTheUserChangesBetweenTheTwoStays() = runBlocking {
        twoDays()
        restore("full")
        live.vehicleDao().run { update(getAll().single().let { VehicleEntity(it.id, it.transport, it.createdMillis, "Mine", null, null, null, true, null) }) }
        live.spotPhotoDao().put(SpotPhotoEntity(SpotPhotoEntity.PIN, 1, byteArrayOf(9)))
        live.pinDetailsDao().setNote(1, "mine")
        live.parkingMarkDao().run { update(getAll().single().copy(note = "mine")) }

        restore("small")

        assertEquals("Mine", live.vehicleDao().getAll().single().name)
        assertEquals("mine", live.parkPinDao().getAll().first().note)
        assertEquals(listOf<Byte>(9), live.spotPhotoDao().get(SpotPhotoEntity.PIN, 1)?.toList())
        assertEquals("mine", live.parkingMarkDao().getAll().single().note)
    }

    @Test
    fun aRestoreOnAPhoneThatWasNotEmptyLeavesItsOwnStateAlone() = runBlocking {
        twoDays()
        val volvo = live.vehicleDao().insert(VehicleEntity(0, "VEHICLE", 1, "Here", null, null, null, true, null))
        live.parkPinDao().insertAll(old.parkPinDao().getAll().map { it.copy(id = 0, vehicleId = volvo, note = "here", removedMillis = 5, removedBy = "USER") })

        restore("full", "small")

        assertEquals("Here", live.vehicleDao().getAll().single().name)
        assertEquals(listOf("here" to 5L, "here" to 5L), live.parkPinDao().getAll().map { it.note to it.removedMillis })
    }

    @Test
    fun aVehicleThatIsNoLongerTrackedIsNotBroughtBackByTheFullCopyBefore() = runBlocking {
        twoDays()
        clock.advance(Duration.ofHours(1))
        old.vehicleDao().update(VehicleEntity(1, "VEHICLE", 1, null, null, null, null, false, null))
        copy("small", BackupKind.SMALL)

        restore("full", "small")

        assertEquals(emptyList<Boolean>(), live.vehicleDao().getAll().map { it.isTracked })
        assertEquals("linked anew later", listOf(null, null), live.parkPinDao().getAll().map { it.vehicleId })
    }

    @Test
    fun onlyASmallCopyTellsUpToWhenThePinsAreKnownWithoutTheLog() {
        twoDays()
        val log = { _: String, error: Throwable -> throw AssertionError(error) }
        restore("full")
        assertNull(RestoredRowsStore(rowsFile, log).current.pinsKnownUntil)

        restore("small", "full")

        assertEquals(clock.instant(), RestoredRowsStore(rowsFile, log).current.pinsKnownUntil)
    }

    @Test
    fun whatWasRestoredBeingUnreadableOnlyKeepsTheLiveState() = runBlocking {
        twoDays()
        restore("full")
        rowsFile.writeText("nonsense\nPIN x y\n\n")

        restore("small")

        assertTrue(live.parkPinDao().getAll().any { it.lat == 2.0 })
        assertEquals("Volvo", live.vehicleDao().getAll().single().name)
    }
}

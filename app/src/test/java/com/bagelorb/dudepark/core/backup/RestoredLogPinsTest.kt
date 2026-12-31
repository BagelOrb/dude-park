package com.bagelorb.dudepark.core.backup

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.data.RoomActivityEstimateRepository
import com.bagelorb.dudepark.core.data.RoomLocRepository
import com.bagelorb.dudepark.core.data.RoomParkPinRepository
import com.bagelorb.dudepark.core.data.RoomParkingPhotoRepository
import com.bagelorb.dudepark.core.data.RoomVehicleRepository
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.database.ParkPinEntity
import com.bagelorb.dudepark.core.database.VehicleEntity
import com.bagelorb.dudepark.core.pins.ParkPinKeeper
import com.bagelorb.dudepark.core.testing.SimulatedLog
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testBackupRestorer
import com.bagelorb.dudepark.core.testing.testParkPinKeeper
import java.io.File
import java.time.Duration
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The Volvo is driven from home to work. The daily full copy is made halfway, and a small one after it was parked. Then both are restored
 * into an empty app whose keeper looks after each, as in the app.
 */
@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Database::class)
class RestoredLogPinsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val clock = TestClock()
    private val cacheDir = File(context.cacheDir, "restored-log-pins")
    private val rowsFile = File(cacheDir.path + "-rows.txt").also { it.delete() }
    private val store = RestoredRowsStore(rowsFile) { _, error -> throw AssertionError(error) }
    private val files = mutableMapOf<String, File>()
    private lateinit var old: DudeParkDatabase
    private lateinit var live: DudeParkDatabase
    private lateinit var keeper: ParkPinKeeper

    private fun database() = Room.inMemoryDatabaseBuilder(context, DudeParkDatabase::class.java).allowMainThreadQueries().build()

    private fun keeperOf(database: DudeParkDatabase): ParkPinKeeper {
        val vehicles = RoomVehicleRepository(database.vehicleDao())
        val photos = RoomParkingPhotoRepository(database.spotPhotoDao())
        return testParkPinKeeper(
            RoomLocRepository(database.locDao()), RoomActivityEstimateRepository(database.activityEstimateDao()),
            RoomParkPinRepository(database.parkPinDao(), database.pinDetailsDao(), vehicles, photos, clock), clock = clock,
            restored = RestoredLogPins(database, store),
        )
    }

    @Before
    fun setUp() {
        old = database()
        live = database()
        keeper = keeperOf(live)
    }

    @After
    fun tearDown() {
        old.close()
        live.close()
    }

    private fun copy(name: String, kind: BackupKind, of: DudeParkDatabase = old) {
        clock.advance(Duration.ofSeconds(1))
        val taken = checkNotNull(DatabaseSnapshot(of, File(context.cacheDir, "log-pins.db"), clock).take(kind))
        files[name] = taken.file.copyTo(File(context.cacheDir, "log-pins-$name.db"), overwrite = true)
    }

    private suspend fun record(database: DudeParkDatabase, log: SimulatedLog, from: Int = 0) {
        log.locs.drop(from).forEach { RoomLocRepository(database.locDao()).save(it) }
        log.estimates.drop(from).forEach { RoomActivityEstimateRepository(database.activityEstimateDao()).save(it) }
        clock.advance(Duration.between(clock.instant(), log.now))
    }

    /** Returns the log as it went on. */
    private suspend fun driveToWork(): SimulatedLog {
        val volvo = old.vehicleDao().insert(VehicleEntity(0, "VEHICLE", 1, "Volvo", null, null, null, true, null))
        val log = SimulatedLog()
        val home = ParkPinEntity(
            0, log.now.toEpochMilli(), SimulatedLog.latitudeOf(0.0), SimulatedLog.longitudeOf(0.0), "VEHICLE", 0, null, null, volvo,
        )
        old.parkPinDao().insertAll(listOf(home))
        record(old, log.stay(120).drive(8))
        val halfway = log.locs.size
        copy("full", BackupKind.FULL)
        record(old, log.drive(10).stay(30), from = halfway)
        keeperOf(old).onTrackingStopped()
        old.pinDetailsDao().setNote(1, "left it unlocked")
        copy("small", BackupKind.SMALL)
        return log
    }

    /** Has the keeper look when the restore is over; [onTrackingStopped] is the look that can be waited for. */
    private suspend fun restore(vararg names: String) = names.forEach { name ->
        clock.advance(Duration.ofSeconds(1))
        testBackupRestorer(context, live, { files.getValue(it).inputStream() }, cacheDir, restored = store, clock = clock).restore(name)
        keeper.startOver()
        keeper.onTrackingStopped()
    }

    /** Where the pins are, in km from home, and whether the car is there. */
    private suspend fun DudeParkDatabase.parkings() =
        parkPinDao().getAll().map { Math.round((it.lon - 5.0) / (SimulatedLog.longitudeOf(1000.0) - 5.0)) to (it.removedMillis == null) }

    @Test
    fun aPhoneThatDroveOnHasTheCarAtWork() = runBlocking {
        driveToWork()

        assertEquals(listOf(0L to false, 11L to true), old.parkings())
    }

    @Test
    fun theFullCopyAloneHasTheCarWhereItWasSeenLast() = runBlocking {
        driveToWork()
        restore("full")

        assertEquals(listOf(0L to false, 5L to true), live.parkings())
    }

    @Test
    fun theSmallCopyCorrectsWhatTheKeeperMadeOfTheHalfDrive() = runBlocking {
        driveToWork()
        restore("full", "small")

        assertEquals(listOf(0L to false, 11L to true), live.parkings())
        assertEquals(listOf("left it unlocked", null), live.parkPinDao().getAll().map { it.note })
        assertEquals(listOf("Volvo", "Volvo"), live.parkPinDao().getAll().map { live.vehicleDao().getAll().single { v -> v.id == it.vehicleId }.name })
    }

    @Test
    fun theHalfDriveMakesNoPinAfterTheSmallCopy() = runBlocking {
        driveToWork()
        restore("small", "full")

        assertEquals(listOf(0L to false, 11L to true), live.parkings())
    }

    @Test
    fun trackingOnAtWorkAddsNothingInEitherOrder() = runBlocking {
        val log = driveToWork()
        val recorded = log.locs.size
        listOf(listOf("small", "full"), listOf("full", "small")).forEach { order ->
            live.clearAllTables()
            store.save(RestoredRows())
            restore(*order.toTypedArray())
            record(live, log.stay(40), from = maxOf(recorded, log.locs.size - 40))
            keeper.startOver()
            keeper.onTrackingStopped()

            assertEquals("$order", listOf(0L to false, 11L to true), live.parkings())
        }
    }

    @Test
    fun aGuessThatTheUserSaidSomethingAboutStays() = runBlocking {
        driveToWork()
        restore("full")
        live.pinDetailsDao().setNote(2, "really here")
        restore("small")

        assertEquals(listOf("left it unlocked", "really here", null).toSet(), live.parkPinDao().getAll().map { it.note }.toSet())
        assertEquals(3, live.parkPinDao().getAll().size)
    }

    /** The full copy is made when the car stands at work already, but its pin isn't stored yet. */
    private suspend fun parkJustBeforeTheFullCopy() {
        val volvo = old.vehicleDao().insert(VehicleEntity(0, "VEHICLE", 1, "Volvo", null, null, null, true, null))
        val log = SimulatedLog()
        val home = ParkPinEntity(
            0, log.now.toEpochMilli(), SimulatedLog.latitudeOf(0.0), SimulatedLog.longitudeOf(0.0), "VEHICLE", 0, null, null, volvo,
        )
        old.parkPinDao().insertAll(listOf(home))
        record(old, log.stay(120).drive(18).stay(30))
        copy("full", BackupKind.FULL)
        keeperOf(old).onTrackingStopped()
        old.pinDetailsDao().setNote(2, "level 3")
        copy("small", BackupKind.SMALL)
    }

    private fun copyOfANewInstall() = runBlocking {
        val fresh = database()
        fresh.vehicleDao().insert(VehicleEntity(0, "BICYCLE", 5, "Bike", null, null, null, true, null))
        clock.advance(Duration.ofHours(1))
        copy("fresh", BackupKind.SMALL, of = fresh)
        fresh.close()
    }

    @Test
    fun aCopyThatKnowsNothingOfTheDriveDeletesNoParking() = runBlocking {
        parkJustBeforeTheFullCopy()
        copyOfANewInstall()
        restore("full", "small", "fresh")

        assertEquals(listOf(null, "level 3"), live.parkPinDao().getAll().map { it.note })
        assertEquals(listOf(0L to false, 11L to true), live.parkings())
    }

    @Test
    fun whatTheUserSaidAfterTheFullCopyCountsMoreThanTheHalfDrive() = runBlocking {
        driveToWork()
        old.parkPinDao().run { update(listOf(getAll().first().copy(removedMillis = null, removedBy = null, keptMillis = clock.millis()))) }
        copy("small", BackupKind.SMALL)
        restore("full", "small")

        assertEquals(listOf(0L to true, 11L to true), live.parkings())
    }

    @Test
    fun norDoesItDeleteAParkingThatOnlyTheLogTellsOf() = runBlocking {
        parkJustBeforeTheFullCopy()
        copyOfANewInstall()
        restore("full", "fresh")

        assertEquals(listOf(0L to false, 11L to true), live.parkings())
    }

    @Test
    fun aCopyMadeHereAfterTheRestoreDeletesNoneEither() = runBlocking {
        parkJustBeforeTheFullCopy()
        testBackupRestorer(context, live, { files.getValue(it).inputStream() }, cacheDir, restored = store, clock = clock).restore("full")
        copy("here", BackupKind.SMALL, of = live)
        keeper.onTrackingStopped()
        restore("here")

        assertEquals(listOf(0L to false, 11L to true), live.parkings())
    }

    @Test
    fun afterDamageTheIdsAreOfOtherParkings() = runBlocking {
        driveToWork()
        restore("full")
        live.close()
        live = database()
        store.forget()
        keeper = keeperOf(live)

        assertEquals("also after a restart", RestoredRows(), RestoredRowsStore(rowsFile) { _, error -> throw AssertionError(error) }.current)
        restore("small", "full")
        assertEquals(listOf(0L to false, 11L to true), live.parkings())
    }

    @Test
    fun aParkingThatFollowsFromWhatTheUserSaidAboutTheLogStays() = runBlocking {
        driveToWork()
        testBackupRestorer(context, live, { files.getValue(it).inputStream() }, cacheDir, restored = store, clock = clock).restore("full")
        keeper.onClassesChanged(0)
        keeper.onTrackingStopped()
        restore("small")

        assertEquals(listOf(0L to false, 5L to true, 11L to true), live.parkings())
    }

    @Test
    fun theCarThatIsDrivenAwayAfterTheRestoreStaysGoneWhenTheCopyIsRestoredAgain() = runBlocking {
        val log = driveToWork()
        restore("full", "small")
        val recorded = log.locs.size
        record(live, log.stay(5).drive(10).stay(30), from = recorded)
        keeper.onTrackingStopped()
        restore("small", "full")

        assertEquals(listOf(0L to false, 11L to false, 17L to true), live.parkings())
    }
}

package com.bagelorb.dudepark.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.database.toEntity
import com.bagelorb.dudepark.core.model.LatLon
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.Picture
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testParkPinRules
import com.bagelorb.dudepark.core.vehicles.VehicleActions
import com.bagelorb.dudepark.domain.pins.NewPin
import com.bagelorb.dudepark.domain.pins.PinChanges
import com.bagelorb.dudepark.domain.pins.Place
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The park pins on a real in-memory Room database. */
@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Database::class)
class ParkPinRepositoryTest {
    private lateinit var database: DudeParkDatabase
    private lateinit var pins: RoomParkPinRepository
    private lateinit var vehicles: RoomVehicleRepository
    private lateinit var photos: RoomParkingPhotoRepository
    private val clock = TestClock()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, DudeParkDatabase::class.java).allowMainThreadQueries().build()
        vehicles = RoomVehicleRepository(database.vehicleDao())
        photos = RoomParkingPhotoRepository(database.spotPhotoDao())
        pins = RoomParkPinRepository(database.parkPinDao(), database.pinDetailsDao(), vehicles, photos, clock)
    }

    @After
    fun tearDown() = database.close()

    private fun new(time: Long, transport: Transport = Transport.VEHICLE) = NewPin(transport, time, Place(52.5, 4.5))

    private suspend fun add(vararg new: NewPin) = pins.apply(PinChanges(emptyMap(), emptySet(), new.toList()))

    private suspend fun parked() = pins.observeParked().first()

    @Test
    fun aPinKnowsWhereItWasPutItsNoteAndWhetherItHasAPhoto() = runBlocking {
        add(new(1000))
        val found = parked().single()

        assertTrue(pins.move(1, LatLon(52.6, 4.6)) && pins.setNote(1, "level 2"))
        photos.set(Photographed.Pin(1), Picture(byteArrayOf(1)))
        assertEquals(found.copy(saidMillis = clock.millis(), movedTo = LatLon(52.6, 4.6), note = "level 2", hasPhoto = true), parked().single())

        pins.move(1, LatLon(52.5, 4.5))
        pins.setNote(1, " ")
        photos.set(Photographed.Pin(1), null)
        assertEquals("the user still said where it is", found.copy(saidMillis = clock.millis()), parked().single())
        assertFalse(pins.move(9, LatLon(52.6, 4.6)) || pins.setNote(9, "x"))
    }

    @Test
    fun thePhotoOfAMarkLastsUntilTheMarkIsDeletedForGood() = runBlocking {
        val marks = RoomParkingMarkRepository(database.parkingMarkDao(), clock)
        val ids = listOf(1L, 2L).map { marks.add(it, LatLon(52.0, 5.0), null).id }
        val all = ids.map { Photographed.Mark(it) } + Photographed.Pin(ids.first())
        all.forEach { photos.set(it, Picture(byteArrayOf(1))) }
        marks.delete(ids.first())
        assertEquals(3, all.count { photos.observe(it).first() != null })

        photos.deleteOfDeletedMarks()

        assertEquals(all.drop(1), all.filter { photos.observe(it).first() != null })
    }

    @Test
    fun whoAddsPinsGetsTheirIds() = runBlocking {
        add(new(1000))

        assertEquals(listOf(2L, 3L), add(new(3000), new(2000)))
        assertEquals(emptyList<Long>(), pins.apply(PinChanges(mapOf(1L to 1500L), emptySet(), emptyList())))
    }

    @Test
    fun addedPinsComeBackWholeAndOldestFirst() = runBlocking {
        add(new(2000), new(1000, Transport.BICYCLE))

        assertEquals(
            listOf(
                ParkPin(2, 1000, 52.5, 4.5, Transport.BICYCLE, clock.millis()),
                ParkPin(1, 2000, 52.5, 4.5, Transport.VEHICLE, clock.millis()),
            ),
            parked(),
        )
    }

    @Test
    fun pinsThatTripsConnectShareOneVehicleSoANameIsStoredOnce() = runBlocking {
        add(new(1000).copy(takenMillis = 1500), new(2000), new(2000, Transport.BICYCLE))

        pins.linkVehicles(500.0)
        val linked = pins.observeAll().first().map { it.vehicle }
        pins.linkVehicles(500.0) // a second time changes nothing
        assertEquals(linked, pins.observeAll().first().map { it.vehicle })
        val car = Vehicle(1, Transport.VEHICLE, 1000, isTracked = false)
        assertEquals(listOf(car, car, Vehicle(2, Transport.BICYCLE, 2000, isTracked = false)), linked)

        vehicles.update(car.copy(name = "Volvo", isTracked = true))
        assertEquals(listOf("Volvo", "Volvo", null), pins.observeAll().first().map { it.vehicle?.name })
    }

    @Test
    fun aPinThatTurnsOutToBeOfMyVehicleTakesThoseConnectedWithItAlong() = runBlocking {
        add(new(1000).copy(takenMillis = 1500), new(2000))
        pins.linkVehicles(500.0)
        val volvo = database.vehicleDao().insert(Vehicle(0, Transport.VEHICLE, 5, "Volvo").toEntity())

        pins.apply(PinChanges(emptyMap(), emptySet(), emptyList(), vehicles = mapOf(1L to volvo)))
        pins.linkVehicles(500.0)

        assertEquals(listOf("Volvo", "Volvo"), pins.observeAll().first().map { it.vehicle?.name })
        assertEquals(1, vehicles.observeAll().first().size)
    }

    @Test
    fun whatIsTakenBackIsEveryRemovalButOneByTheUser() = runBlocking {
        add(new(1000).copy(takenMillis = 1500), new(2000), new(3000))
        val before = pins.observeAll().first().drop(1)
        val by = listOf(PinRemoval.By.CORRECTION, PinRemoval.By.USER)
        val after = before.zip(by) { pin, who -> pin.copy(removal = PinRemoval(3500, who)) }
        checkNotNull(pins.replace(before, after, setOf(1, 2, 3)))

        pins.apply(PinChanges(emptyMap(), setOf(1, 2, 3), emptyList()))

        assertEquals(listOf(1L, 2L), parked().map { it.id })
    }

    @Test
    fun aTripCanTakeAPinAtAnotherTimeButNotOneThatTheUserRemoved() = runBlocking {
        add(new(1000).copy(takenMillis = 1500), new(2000))
        pins.remove(2)
        val byUser = pins.observeAll().first().last().removal

        pins.apply(PinChanges(mapOf(1L to 1000L, 2L to 2000L), emptySet(), emptyList()))

        assertEquals(listOf(PinRemoval(1000, PinRemoval.By.TRIP), byUser), pins.observeAll().first().map { it.removal })
    }

    @Test
    fun twoUntrackedVehiclesThatTurnOutToBeOneBecomeOneRow() = runBlocking {
        add(new(1000), NewPin(Transport.VEHICLE, 2000, Place(52.9, 4.5)))
        pins.linkVehicles(500.0)
        assertEquals(2, vehicles.observeAll().first().size)

        pins.apply(PinChanges(mapOf(1L to 4000L, 2L to 3000L), emptySet(), listOf(new(4000))))
        pins.linkVehicles(500.0)

        assertEquals(1, pins.observeAll().first().map { it.vehicle }.distinct().size)
        assertEquals(1, vehicles.observeAll().first().size)
    }

    @Test
    fun aSwapRightAfterARestoreHasForgottenTheUntrackedVehiclesStillWorksAndCanBeUndone() = runBlocking {
        add(new(1000).copy(takenMillis = 1500), new(2000))
        pins.linkVehicles(500.0)
        val actions = VehicleActions(vehicles, pins, { testParkPinRules }, clock) {}
        database.parkPinDao().forgetAllOthers()
        val shown = actions.swapOptions(2).first()

        val undo = checkNotNull(actions.swap(2, shown.single()))
        pins.linkVehicles(500.0)
        assertEquals(listOf(true, true), pins.observeAll().first().map { it.vehicle?.isTracked })

        assertTrue(actions.undo(undo))
        pins.linkVehicles(500.0)
        assertEquals(listOf(false), vehicles.observeAll().first().map { it.isTracked })
    }

    @Test
    fun replacingPinsStoresWhetherTheirVehiclesAreTrackedButOneWithALookStaysThat() = runBlocking {
        add(new(1000), new(2000))
        pins.linkVehicles(500.0)
        val before = parked()
        val after = before.map { it.copy(vehicle = it.vehicle?.copy(isTracked = true)) }

        assertEquals(after, pins.replace(before, after, known = setOf(1, 2)))
        assertEquals(after, parked())

        vehicles.update(checkNotNull(after[0].vehicle).copy(color = "red"))
        pins.replace(after, before, known = setOf(1, 2))
        assertEquals(listOf(true, false), parked().map { it.vehicle?.isTracked })
    }

    @Test
    fun aPinSetByHandIsAddedAndUndoingThatDeletesIt() = runBlocking {
        add(new(1000))
        val before = parked()
        val car = Vehicle(-1, Transport.VEHICLE, 5, "Red car")
        val set = ParkPin(0, 2000, 52.6, 4.6, Transport.VEHICLE, 5, vehicle = car, saidMillis = 9, isSet = true, note = "level 2")

        val after = checkNotNull(pins.replace(before, before + set, known = setOf(1)))

        assertEquals(set.copy(id = 2, vehicle = car.copy(id = 1)), after.last())
        assertEquals(after, parked())
        assertEquals(before, pins.replace(after, before, known = setOf(1, 2)))
        assertEquals(before, parked())
    }

    @Test
    fun aFormerVehicleIsNeitherClaimedNorForgotten() = runBlocking {
        add(new(1000).copy(takenMillis = 1500))
        pins.linkVehicles(500.0)
        val vehicle = checkNotNull(pins.observeAll().first().single().vehicle)
        vehicles.update(vehicle.copy(name = "Rental"))

        assertFalse(pins.claim(1))
        add(new(2000))
        pins.linkVehicles(500.0)
        database.parkPinDao().forgetAllOthers()

        assertEquals(listOf("Rental", null), pins.observeAll().first().map { it.vehicle?.name })
    }

    @Test
    fun aRemovedVehicleIsBackAsItWasOnceThatIsUndone() = removeAndUndo(name = "Volvo")

    /** Nothing tells it from a guess in between. */
    @Test
    fun aRemovedVehicleWithoutANameIsBackToo() = removeAndUndo(name = null)

    private fun removeAndUndo(name: String?) = runBlocking {
        val actions = VehicleActions(vehicles, pins, { testParkPinRules }, clock) {}
        add(new(1000).copy(takenMillis = 1500), new(2000))
        pins.linkVehicles(500.0)
        pins.claim(2)
        val vehicle = checkNotNull(pins.observeAll().first().last().vehicle).copy(name = name)
        vehicles.update(vehicle)
        pins.move(2, LatLon(52.6, 4.6))
        pins.setNote(2, "level 2")
        val before = pins.observeAll().first()

        val undo = checkNotNull(actions.remove(vehicle.id))
        assertTrue(parked().isEmpty() && vehicles.observeAll().first().none { it.isTracked })
        pins.linkVehicles(500.0) // as the keeper can meanwhile

        assertTrue(actions.undo(undo))
        assertEquals(before, pins.observeAll().first())
    }

    @Test
    fun aFormerVehicleWithOnlyANumberPlateIsNotForgotten() = runBlocking {
        val id = database.vehicleDao().insert(Vehicle(0, Transport.VEHICLE, 5, isTracked = false, plate = "AB-123-C").toEntity())
        add(new(1000).copy(vehicleId = id))

        database.parkPinDao().forgetAllOthers()
        database.parkPinDao().setTracked(id)
        database.parkPinDao().setOther(id)

        val vehicle = pins.observeAll().first().single().vehicle
        assertEquals("setOther leaves it tracked", "AB-123-C" to true, vehicle?.let { it.plate to it.isTracked })
        assertTrue("once removed", checkNotNull(vehicle).copy(isTracked = false).isFormer)
    }

    @Test
    fun claimingAPinTracksItsVehicleOnAllItsParkingsOnce() = runBlocking {
        add(new(1000).copy(takenMillis = 1500), new(2000))
        pins.linkVehicles(500.0)

        assertTrue(pins.claim(2))
        assertEquals(listOf(true, true), pins.observeAll().first().map { it.vehicle?.isTracked })
        assertFalse(pins.claim(2))
    }

    @Test
    fun pinsAreReplacedAllOrNoneAndOnlyWhileTheyAreAsGiven() = runBlocking {
        add(new(1000), new(2000))
        val before = parked()
        val after = listOf(before[0].copy(removal = PinRemoval(1500, PinRemoval.By.CORRECTION)), before[1].copy(keptMillis = 7))

        assertNull("another one was added", pins.replace(before, after, known = setOf(1)))
        assertEquals(before, parked())
        add(new(3000, Transport.BICYCLE))
        assertEquals(after, pins.replace(before, after, known = setOf(1, 2)))
        assertEquals(after, pins.observeAll().first().take(2))
        assertNull("they are no longer as given", pins.replace(before, before, known = setOf(1, 2)))
        assertEquals(after, pins.observeAll().first().take(2))
    }

    @Test
    fun replacingAPinKeepsWhatTheUserAddedToItSince() = runBlocking {
        add(new(1000), new(2000))
        val before = parked()
        val after = before.map { it.copy(keptMillis = 7, saidMillis = 8) }
        pins.move(1, LatLon(52.6, 4.6))
        pins.setNote(1, "level 2")
        pins.replace(before, after, known = setOf(1, 2))
        pins.setNote(2, "level 3")

        assertEquals(before, pins.replace(after, before, known = setOf(1, 2)))

        val moved = before[0].copy(saidMillis = clock.millis(), movedTo = LatLon(52.6, 4.6), note = "level 2")
        assertEquals(listOf(moved, before[1].copy(note = "level 3")), parked())
    }

    @Test
    fun replacingAPinStoresItsNewPlaceAndUndoingThatTheOldOne() = runBlocking {
        add(new(1000))
        val before = parked()
        val after = before.map { it.copy(movedTo = LatLon(52.6, 4.6), note = "level 2") }

        assertEquals(after, pins.replace(before, after, known = setOf(1)))
        assertEquals(after, parked())
        pins.replace(after, before, known = setOf(1))
        assertEquals(before, parked())
    }

    @Test
    fun movingAPinThatIsGoneDoesNotSayThatItStandsThere() = runBlocking {
        add(new(1000))
        pins.apply(PinChanges(mapOf(1L to 1900L), emptySet(), emptyList()))

        assertTrue(pins.move(1, LatLon(52.6, 4.6)))

        assertEquals(LatLon(52.6, 4.6) to null, pins.observeAll().first().single().let { it.movedTo to it.saidMillis })
    }

    @Test
    fun replacingPinsStoresTheirNewVehiclesOnceEach() = runBlocking {
        add(new(1000), new(2000), new(3000))
        val volvo = Vehicle(-1, Transport.VEHICLE, 5, "Volvo")
        val fiat = Vehicle(-2, Transport.VEHICLE, 6, "Fiat")
        val before = parked()

        val after = pins.replace(before, listOf(before[0].copy(vehicle = volvo), before[1].copy(vehicle = fiat), before[2].copy(vehicle = volvo)), setOf(1, 2, 3))

        assertEquals(after, parked())
        assertEquals(listOf(volvo.copy(id = 1), fiat.copy(id = 2), volvo.copy(id = 1)), parked().map { it.vehicle })
        assertEquals(2, vehicles.observeAll().first().size)
    }

    @Test
    fun aPinHasItsVehicleAsItIsNow() = runBlocking {
        val volvo = Vehicle(0, Transport.VEHICLE, 5, "Volvo", "van", "red", Picture(byteArrayOf(1, 2)), plate = "AB-123-C")
        val id = database.vehicleDao().insert(volvo.toEntity())
        add(new(1000).copy(vehicleId = id), new(2000))
        assertEquals(listOf(volvo.copy(id = id), null), parked().map { it.vehicle })
        assertEquals(listOf(volvo.copy(id = id), null), pins.parkedOrSince(0).map { it.vehicle })

        assertTrue(vehicles.update(volvo.copy(id = id, name = "V60")))
        pins.apply(PinChanges(emptyMap(), emptySet(), emptyList(), vehicles = mapOf(2L to id)))

        assertEquals(listOf("V60", "V60"), parked().map { it.vehicle?.name })
        assertFalse(vehicles.update(volvo.copy(id = 9)))
        vehicles.delete(id)
        assertEquals("two pins are of it", listOf("V60"), vehicles.observeAll().first().map { it.name })
    }

    @Test
    fun oneChangeRemovesAndAdds() = runBlocking {
        add(new(1000))
        pins.apply(PinChanges(mapOf(1L to 1900L), emptySet(), listOf(new(2000))))

        assertEquals(listOf(2000L), parked().map { it.timeMillis })
        assertEquals(PinRemoval(1900, PinRemoval.By.TRIP), pins.parkedOrSince(0).first().removal)
    }

    @Test
    fun allPinsHoldTheRemovedOnesToo() = runBlocking {
        add(new(1000), new(2000))
        pins.remove(1)

        assertEquals(listOf(PinRemoval.By.USER, null), pins.observeAll().first().map { it.removal?.by })
    }

    @Test
    fun aRemovalIsTakenBackOnlyByWhoDidIt() = runBlocking {
        add(new(1000), new(2000))
        pins.remove(1)
        pins.apply(PinChanges(mapOf(2L to 1900L), setOf(1), emptyList()))
        assertEquals(emptyList<ParkPin>(), parked())

        assertFalse(pins.putBack(2))
        pins.apply(PinChanges(emptyMap(), setOf(2), emptyList()))
        assertEquals(listOf(2L), parked().map { it.id })
    }

    @Test
    fun aRemovedPinIsStillKnownAndCanBePutBack() = runBlocking {
        add(new(1000))

        assertTrue(pins.remove(1))
        assertEquals(emptyList<ParkPin>(), parked())
        assertEquals(listOf(PinRemoval(clock.millis(), PinRemoval.By.USER)), pins.parkedOrSince(1000).map { it.removal })

        assertTrue(pins.putBack(1))
        assertEquals(listOf(1000L), parked().map { it.timeMillis })
    }

    @Test
    fun removingOrPuttingBackWhatIsNotThereDoesNothing() = runBlocking {
        add(new(1000))

        assertFalse(pins.remove(7))
        assertFalse(pins.putBack(1))
        pins.remove(1)
        assertFalse(pins.remove(1))
    }

    @Test
    fun parkedOrSinceHasOldPinsOnlyWhileTheyAreThere() = runBlocking {
        add(new(1000), new(2000), new(3000))
        pins.remove(1)
        pins.apply(PinChanges(mapOf(3L to 1L), emptySet(), emptyList()))

        assertEquals(listOf(1000L, 2000L, 3000L), pins.parkedOrSince(2500).map { it.timeMillis }) // the first was removed since
        assertEquals(listOf(2000L), pins.parkedOrSince(clock.millis() + 1).map { it.timeMillis })
    }

    @Test
    fun aNewPinThatATripTookAgainIsStoredAsRemoved() = runBlocking<Unit> {
        add(NewPin(Transport.VEHICLE, 1000, Place(52.5, 4.5), takenMillis = 1500))

        assertEquals(PinRemoval(1500, PinRemoval.By.TRIP), pins.parkedOrSince(0).single().removal)
    }

    @Test
    fun aPinIsAsAccurateAsTheEndOfItsTripUntilTheUserSaysOtherwiseAndUndoingThatBringsItBack() = runBlocking {
        val found = LatLon(52.5, 4.5, 17f)
        add(NewPin(Transport.VEHICLE, 1000, found.let { Place(it.latitude, it.longitude, it.accuracyMeters) }))
        assertEquals(17f, parked().single().accuracyMeters)

        pins.move(1, found.copy(accuracyMeters = 5f))
        assertEquals(found.copy(accuracyMeters = 5f) to 17f, parked().single().let { it.movedTo to it.accuracyMeters })

        pins.move(1, found)
        assertEquals(null to 17f, parked().single().let { it.movedTo to it.accuracyMeters })
    }
}

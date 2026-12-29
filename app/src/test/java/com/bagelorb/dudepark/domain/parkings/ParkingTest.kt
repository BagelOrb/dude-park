package com.bagelorb.dudepark.domain.parkings

import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.testing.TestKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

/** Latitudes are a hundredth of a degree (about a kilometre) apart per whole number of [at]. */
@Category(TestKind.Logic::class)
class ParkingTest {
    private fun at(n: Int) = 52.0 + n / 100.0

    private fun pin(id: Long, time: Long, place: Int = id.toInt(), transport: Transport = Transport.VEHICLE, removal: PinRemoval? = null, created: Long = time) =
        ParkPin(id, time, at(place), 5.0, transport, created, removal)

    private fun mark(id: Long, time: Long, place: Int = id.toInt(), created: Long = time) = ParkingMark(id, time, at(place), 5.0, null, created)

    private fun current(pins: List<ParkPin>, marks: List<ParkingMark> = emptyList(), showsGuesses: Boolean = true) =
        currentParkings(pins, marks, pins.mapNotNull { it.vehicle }.distinct(), nearMeters = 100.0, showsGuesses)

    private val CurrentParkings.isEmpty get() = this == CurrentParkings()

    private val CurrentParkings.sources get() = (parked + guesses).map { it.source }

    @Test
    fun withoutPinsAndMarksThereIsNoParking() {
        assertTrue(current(emptyList()).isEmpty)
    }

    @Test
    fun theNewestPinOfEachTransportIsParkedAndTheNewestComesFirst() {
        val parkings = current(listOf(pin(1, 100), pin(2, 200), pin(3, 300, transport = Transport.BICYCLE)))

        assertEquals(listOf(ParkingSource.Pin(3), ParkingSource.Pin(2)), parkings.sources)
        assertEquals(emptyList<Parking>(), parkings.left)
    }

    @Test
    fun everyVehicleIsParkedAndAPinWithoutOneOnlyWhenItIsTheNewest() {
        val volvo = Vehicle(1, Transport.VEHICLE, 0)
        val fiat = Vehicle(2, Transport.VEHICLE, 0)
        val cars = listOf(pin(1, 100).copy(vehicle = volvo), pin(2, 200), pin(3, 300).copy(vehicle = fiat), pin(4, 400).copy(vehicle = volvo))

        assertEquals(listOf(ParkingSource.Pin(4), ParkingSource.Pin(3)), current(cars).sources)
        assertEquals(listOf(ParkingSource.Pin(4), ParkingSource.Pin(3), ParkingSource.Pin(5)), current(cars + pin(5, 500)).sources)
        assertEquals(listOf(volvo, fiat), current(cars).parked.map { it.vehicle })
    }

    private val myCar = Vehicle(1, Transport.VEHICLE, 0, "Red car")

    @Test
    fun withoutGuessesOnlyTrackedVehiclesAreShown() {
        val tracked = pin(1, 100).copy(vehicle = myCar)
        val left = tracked.copy(removal = PinRemoval(150, PinRemoval.By.TRIP))

        assertEquals(listOf(ParkingSource.Pin(1)), current(listOf(tracked, pin(2, 200)), showsGuesses = false).sources)
        assertTrue(current(listOf(pin(2, 200)), showsGuesses = false).isEmpty)
        assertEquals("where the car left from", 150L, current(listOf(left, pin(2, 200)), showsGuesses = false).left.single().leftMillis)
        assertTrue(current(listOf(pin(2, 200, removal = PinRemoval(250, PinRemoval.By.TRIP))), showsGuesses = false).isEmpty)
    }

    @Test
    fun aGuessFromBeforeMyCarWasLastParkedDoesNotTurnUpWhenItLeaves() {
        val left = pin(2, 200, removal = PinRemoval(250, PinRemoval.By.TRIP)).copy(vehicle = myCar)

        assertEquals(CurrentParkings(left = current(listOf(left)).left), current(listOf(pin(1, 100), left)))
        assertEquals("a newer one does", listOf(ParkingSource.Pin(3)), current(listOf(left, pin(3, 300))).guesses.map { it.source })
    }

    @Test
    fun eachOfMyVehiclesIsWhereItIsOrWasLast() {
        val van = Vehicle(2, Transport.VEHICLE, 0, "Van")
        val bus = Vehicle(3, Transport.VEHICLE, 0, isTracked = false)
        val pins = listOf(pin(1, 100).copy(vehicle = myCar), pin(2, 200, removal = PinRemoval(250, PinRemoval.By.TRIP)).copy(vehicle = van))

        val parkings = currentParkings(pins, emptyList(), listOf(myCar, van, bus), nearMeters = 100.0, showsGuesses = true)

        assertEquals(listOf(myCar) to listOf(van), parkings.parked.map { it.vehicle } to parkings.left.map { it.vehicle })
    }

    @Test
    fun myCarIsNotShownOnceTheUserRemovedItsOnlyParking() {
        assertTrue(current(listOf(pin(1, 100, removal = PinRemoval(150, PinRemoval.By.USER)).copy(vehicle = myCar))).isEmpty)
    }

    @Test
    fun myCarStaysMyCarWhereAMarkWasMadeToo() {
        assertEquals(listOf(ParkingSource.Pin(1)), current(listOf(pin(1, 100, place = 5).copy(vehicle = myCar)), listOf(mark(5, 200))).sources)
    }

    @Test
    fun aVehicleThatIRemovedIsNotOnHomeButIsNoGuessInTheHistory() {
        val former = myCar.copy(name = "Rental", isTracked = false)
        val pins = listOf(pin(1, 100, removal = PinRemoval(150, PinRemoval.By.TRIP)).copy(vehicle = former), pin(2, 200, removal = PinRemoval(250, PinRemoval.By.CORRECTION)).copy(vehicle = former))

        assertTrue(current(pins).isEmpty)
        assertEquals(listOf(false, false), parkingHistory(pins, emptyList()).map { it.isGuess })
    }

    @Test
    fun aGuessBesideMyCarIsNotShownTwice() {
        val tracked = pin(1, 100).copy(vehicle = myCar)

        assertEquals(listOf(ParkingSource.Pin(1)), current(listOf(tracked, pin(2, 200, place = 1))).sources)
        assertEquals(2, current(listOf(tracked, pin(2, 200, place = 1, transport = Transport.BICYCLE))).sources.size)
    }

    @Test
    fun myCarIsOnlyWhereItWasLast() {
        val old = pin(1, 100).copy(vehicle = myCar)
        val left = pin(2, 200, removal = PinRemoval(250, PinRemoval.By.TRIP)).copy(vehicle = myCar)

        assertEquals(emptyList<ParkingSource>(), current(listOf(old, left)).sources)
    }

    @Test
    fun aPlaceTheUserSetsEndsAnEarlierMarkButNotALaterOne() {
        val set = pin(1, 100).copy(vehicle = myCar, isSet = true, saidMillis = 300)

        assertEquals(listOf(ParkingSource.Pin(1)), current(listOf(set), listOf(mark(5, 200))).sources)
        assertEquals(listOf(ParkingSource.Mark(5), ParkingSource.Pin(1)), current(listOf(set), listOf(mark(5, 200, created = 400))).sources)
    }

    @Test
    fun anOlderPinOfAVehicleThatNothingWasSaidAboutIsNotShown() {
        val cars = listOf(1L, 2L).map { pin(it, it * 100).copy(vehicle = Vehicle(it, Transport.VEHICLE, it, isTracked = false)) }

        assertEquals(listOf(ParkingSource.Pin(2)), current(cars).sources)
    }

    @Test
    fun aMarkHoldsBesideAnOlderPin() {
        assertEquals(listOf(ParkingSource.Mark(5), ParkingSource.Pin(1)), current(listOf(pin(1, 100)), listOf(mark(5, 200))).sources)
    }

    @Test
    fun aMarkMadeNowForAnEarlierTimeHoldsAgainstThePinsOfThen() {
        val parkings = current(listOf(pin(1, 300, transport = Transport.BICYCLE)), listOf(mark(5, time = 200, created = 400)))

        assertEquals(listOf(ParkingSource.Mark(5), ParkingSource.Pin(1)), parkings.sources)
    }

    @Test
    fun aPinThatIsOnlyStoredAfterTheMarkButIsOfBeforeItTakesNothingFromIt() {
        val parkings = current(listOf(pin(1, time = 100, created = 300)), listOf(mark(5, 200)))

        assertEquals(ParkingSource.Mark(5), parkings.sources.first())
    }

    @Test
    fun aLaterTripEndsTheMark() {
        assertEquals(listOf(ParkingSource.Pin(1)), current(listOf(pin(1, 300)), listOf(mark(5, 200))).sources)
        val alsoLeft = pin(1, 300, removal = PinRemoval(400, PinRemoval.By.TRIP))
        assertEquals(emptyList<Parking>(), current(listOf(alsoLeft), listOf(mark(5, 200))).parked)
    }

    @Test
    fun aPinAtTheMarkIsTheSameParking() {
        assertEquals(listOf(ParkingSource.Mark(5)), current(listOf(pin(1, 100, place = 5)), listOf(mark(5, 200))).sources)
    }

    @Test
    fun whenATripTookTheLastPinItIsTheParkingThatWasLeft() {
        val parkings = current(listOf(pin(1, 100, removal = PinRemoval(150, PinRemoval.By.TRIP))))

        assertEquals(emptyList<Parking>(), parkings.parked)
        assertEquals(150L, parkings.guesses.single().leftMillis)
    }

    @Test
    fun aPinTheUserRemovedIsNeitherParkedNorLeft() {
        assertTrue(current(listOf(pin(1, 100, removal = PinRemoval(150, PinRemoval.By.USER)))).isEmpty)
    }

    @Test
    fun theHistoryHasMarksAndPinsNewestFirstWithoutTheOnesTheUserRemoved() {
        val pins = listOf(pin(1, 100, removal = PinRemoval(150, PinRemoval.By.TRIP)), pin(2, 200, removal = PinRemoval(250, PinRemoval.By.USER)), pin(3, 300))
        val twice = listOf(mark(5, 250), mark(6, 250, place = 5, created = 400))

        assertEquals(listOf(ParkingSource.Pin(3), ParkingSource.Mark(6), ParkingSource.Pin(1)), parkingHistory(pins, twice).map { it.source })
    }

    @Test
    fun aPinTheKeeperTookBackNeitherEndsAMarkNorWasAParking() {
        val takenBack = pin(1, 300, removal = PinRemoval(300, PinRemoval.By.TRIP))

        assertEquals(listOf(ParkingSource.Mark(5)), current(listOf(takenBack), listOf(mark(5, 200))).sources)
        assertTrue(current(listOf(takenBack)).isEmpty)
        assertEquals(emptyList<Parking>(), parkingHistory(listOf(takenBack), emptyList()))
    }

    @Test
    fun aLaterPinThatTheUserRemovedDoesNotEndAMark() {
        val removed = pin(1, 300, removal = PinRemoval(400, PinRemoval.By.USER))

        assertEquals(listOf(ParkingSource.Mark(5)), current(listOf(removed), listOf(mark(5, 200))).sources)
    }

    @Test
    fun aVehicleThatIRemovedIsNoGuessOnHomeEither() {
        val former = myCar.copy(name = "Rental", isTracked = false)

        assertTrue(current(listOf(pin(1, 100).copy(vehicle = former))).isEmpty)
    }
}

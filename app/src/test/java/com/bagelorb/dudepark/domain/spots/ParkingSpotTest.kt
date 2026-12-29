package com.bagelorb.dudepark.domain.spots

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
class ParkingSpotTest {
    private fun at(n: Int) = 52.0 + n / 100.0

    private fun pin(id: Long, time: Long, place: Int = id.toInt(), transport: Transport = Transport.VEHICLE, removal: PinRemoval? = null, created: Long = time) =
        ParkPin(id, time, at(place), 5.0, transport, created, removal)

    private fun mark(id: Long, time: Long, place: Int = id.toInt(), created: Long = time) = ParkingMark(id, time, at(place), 5.0, null, created)

    private fun current(pins: List<ParkPin>, marks: List<ParkingMark> = emptyList(), showsGuesses: Boolean = true) =
        currentSpots(pins, marks, pins.mapNotNull { it.vehicle }.distinct(), nearMeters = 100.0, showsGuesses)

    private val CurrentSpots.isEmpty get() = this == CurrentSpots()

    private val CurrentSpots.sources get() = (parked + guesses).map { it.source }

    @Test
    fun withoutPinsAndMarksThereIsNoSpot() {
        assertTrue(current(emptyList()).isEmpty)
    }

    @Test
    fun theNewestPinOfEachTransportIsParkedAndTheNewestComesFirst() {
        val spots = current(listOf(pin(1, 100), pin(2, 200), pin(3, 300, transport = Transport.BICYCLE)))

        assertEquals(listOf(SpotSource.Pin(3), SpotSource.Pin(2)), spots.sources)
        assertEquals(emptyList<ParkingSpot>(), spots.left)
    }

    @Test
    fun everyVehicleIsParkedAndAPinWithoutOneOnlyWhenItIsTheNewest() {
        val volvo = Vehicle(1, Transport.VEHICLE, 0)
        val fiat = Vehicle(2, Transport.VEHICLE, 0)
        val cars = listOf(pin(1, 100).copy(vehicle = volvo), pin(2, 200), pin(3, 300).copy(vehicle = fiat), pin(4, 400).copy(vehicle = volvo))

        assertEquals(listOf(SpotSource.Pin(4), SpotSource.Pin(3)), current(cars).sources)
        assertEquals(listOf(SpotSource.Pin(4), SpotSource.Pin(3), SpotSource.Pin(5)), current(cars + pin(5, 500)).sources)
        assertEquals(listOf(volvo, fiat), current(cars).parked.map { it.vehicle })
    }

    private val myCar = Vehicle(1, Transport.VEHICLE, 0, "Red car")

    @Test
    fun withoutGuessesOnlyTrackedVehiclesAreShown() {
        val tracked = pin(1, 100).copy(vehicle = myCar)
        val left = tracked.copy(removal = PinRemoval(150, PinRemoval.By.TRIP))

        assertEquals(listOf(SpotSource.Pin(1)), current(listOf(tracked, pin(2, 200)), showsGuesses = false).sources)
        assertTrue(current(listOf(pin(2, 200)), showsGuesses = false).isEmpty)
        assertEquals("where the car left from", 150L, current(listOf(left, pin(2, 200)), showsGuesses = false).left.single().leftMillis)
        assertTrue(current(listOf(pin(2, 200, removal = PinRemoval(250, PinRemoval.By.TRIP))), showsGuesses = false).isEmpty)
    }

    @Test
    fun aGuessFromBeforeMyCarWasLastParkedDoesNotTurnUpWhenItLeaves() {
        val left = pin(2, 200, removal = PinRemoval(250, PinRemoval.By.TRIP)).copy(vehicle = myCar)

        assertEquals(CurrentSpots(left = current(listOf(left)).left), current(listOf(pin(1, 100), left)))
        assertEquals("a newer one does", listOf(SpotSource.Pin(3)), current(listOf(left, pin(3, 300))).guesses.map { it.source })
    }

    @Test
    fun eachOfMyVehiclesIsWhereItIsOrWasLast() {
        val van = Vehicle(2, Transport.VEHICLE, 0, "Van")
        val bus = Vehicle(3, Transport.VEHICLE, 0, isTracked = false)
        val pins = listOf(pin(1, 100).copy(vehicle = myCar), pin(2, 200, removal = PinRemoval(250, PinRemoval.By.TRIP)).copy(vehicle = van))

        val spots = currentSpots(pins, emptyList(), listOf(myCar, van, bus), nearMeters = 100.0, showsGuesses = true)

        assertEquals(listOf(myCar) to listOf(van), spots.parked.map { it.vehicle } to spots.left.map { it.vehicle })
    }

    @Test
    fun myCarIsNotShownOnceTheUserRemovedItsOnlySpot() {
        assertTrue(current(listOf(pin(1, 100, removal = PinRemoval(150, PinRemoval.By.USER)).copy(vehicle = myCar))).isEmpty)
    }

    @Test
    fun myCarStaysMyCarWhereAMarkWasMadeToo() {
        assertEquals(listOf(SpotSource.Pin(1)), current(listOf(pin(1, 100, place = 5).copy(vehicle = myCar)), listOf(mark(5, 200))).sources)
    }

    @Test
    fun aVehicleThatIRemovedIsNotOnHomeButIsNoGuessInTheHistory() {
        val former = myCar.copy(name = "Rental", isTracked = false)
        val pins = listOf(pin(1, 100, removal = PinRemoval(150, PinRemoval.By.TRIP)).copy(vehicle = former), pin(2, 200, removal = PinRemoval(250, PinRemoval.By.CORRECTION)).copy(vehicle = former))

        assertTrue(current(pins).isEmpty)
        assertEquals(listOf(false, false), spotHistory(pins, emptyList()).map { it.isGuess })
    }

    @Test
    fun aGuessBesideMyCarIsNotShownTwice() {
        val tracked = pin(1, 100).copy(vehicle = myCar)

        assertEquals(listOf(SpotSource.Pin(1)), current(listOf(tracked, pin(2, 200, place = 1))).sources)
        assertEquals(2, current(listOf(tracked, pin(2, 200, place = 1, transport = Transport.BICYCLE))).sources.size)
    }

    @Test
    fun myCarIsOnlyWhereItWasLast() {
        val old = pin(1, 100).copy(vehicle = myCar)
        val left = pin(2, 200, removal = PinRemoval(250, PinRemoval.By.TRIP)).copy(vehicle = myCar)

        assertEquals(emptyList<SpotSource>(), current(listOf(old, left)).sources)
    }

    @Test
    fun aPlaceTheUserSetsEndsAnEarlierMarkButNotALaterOne() {
        val set = pin(1, 100).copy(vehicle = myCar, isSet = true, saidMillis = 300)

        assertEquals(listOf(SpotSource.Pin(1)), current(listOf(set), listOf(mark(5, 200))).sources)
        assertEquals(listOf(SpotSource.Mark(5), SpotSource.Pin(1)), current(listOf(set), listOf(mark(5, 200, created = 400))).sources)
    }

    @Test
    fun anOlderPinOfAVehicleThatNothingWasSaidAboutIsNotShown() {
        val cars = listOf(1L, 2L).map { pin(it, it * 100).copy(vehicle = Vehicle(it, Transport.VEHICLE, it, isTracked = false)) }

        assertEquals(listOf(SpotSource.Pin(2)), current(cars).sources)
    }

    @Test
    fun aMarkHoldsBesideAnOlderPin() {
        assertEquals(listOf(SpotSource.Mark(5), SpotSource.Pin(1)), current(listOf(pin(1, 100)), listOf(mark(5, 200))).sources)
    }

    @Test
    fun aMarkMadeNowForAnEarlierTimeHoldsAgainstThePinsOfThen() {
        val spots = current(listOf(pin(1, 300, transport = Transport.BICYCLE)), listOf(mark(5, time = 200, created = 400)))

        assertEquals(listOf(SpotSource.Mark(5), SpotSource.Pin(1)), spots.sources)
    }

    @Test
    fun aPinThatIsOnlyStoredAfterTheMarkButIsOfBeforeItTakesNothingFromIt() {
        val spots = current(listOf(pin(1, time = 100, created = 300)), listOf(mark(5, 200)))

        assertEquals(SpotSource.Mark(5), spots.sources.first())
    }

    @Test
    fun aLaterTripEndsTheMark() {
        assertEquals(listOf(SpotSource.Pin(1)), current(listOf(pin(1, 300)), listOf(mark(5, 200))).sources)
        val alsoLeft = pin(1, 300, removal = PinRemoval(400, PinRemoval.By.TRIP))
        assertEquals(emptyList<ParkingSpot>(), current(listOf(alsoLeft), listOf(mark(5, 200))).parked)
    }

    @Test
    fun aPinAtTheMarkIsTheSameSpot() {
        assertEquals(listOf(SpotSource.Mark(5)), current(listOf(pin(1, 100, place = 5)), listOf(mark(5, 200))).sources)
    }

    @Test
    fun whenATripTookTheLastPinItIsTheSpotThatWasLeft() {
        val spots = current(listOf(pin(1, 100, removal = PinRemoval(150, PinRemoval.By.TRIP))))

        assertEquals(emptyList<ParkingSpot>(), spots.parked)
        assertEquals(150L, spots.guesses.single().leftMillis)
    }

    @Test
    fun aPinTheUserRemovedIsNeitherParkedNorLeft() {
        assertTrue(current(listOf(pin(1, 100, removal = PinRemoval(150, PinRemoval.By.USER)))).isEmpty)
    }

    @Test
    fun theHistoryHasMarksAndPinsNewestFirstWithoutTheOnesTheUserRemoved() {
        val pins = listOf(pin(1, 100, removal = PinRemoval(150, PinRemoval.By.TRIP)), pin(2, 200, removal = PinRemoval(250, PinRemoval.By.USER)), pin(3, 300))
        val twice = listOf(mark(5, 250), mark(6, 250, place = 5, created = 400))

        assertEquals(listOf(SpotSource.Pin(3), SpotSource.Mark(6), SpotSource.Pin(1)), spotHistory(pins, twice).map { it.source })
    }

    @Test
    fun aPinTheKeeperTookBackNeitherEndsAMarkNorWasASpot() {
        val takenBack = pin(1, 300, removal = PinRemoval(300, PinRemoval.By.TRIP))

        assertEquals(listOf(SpotSource.Mark(5)), current(listOf(takenBack), listOf(mark(5, 200))).sources)
        assertTrue(current(listOf(takenBack)).isEmpty)
        assertEquals(emptyList<ParkingSpot>(), spotHistory(listOf(takenBack), emptyList()))
    }

    @Test
    fun aLaterPinThatTheUserRemovedDoesNotEndAMark() {
        val removed = pin(1, 300, removal = PinRemoval(400, PinRemoval.By.USER))

        assertEquals(listOf(SpotSource.Mark(5)), current(listOf(removed), listOf(mark(5, 200))).sources)
    }

    @Test
    fun aVehicleThatIRemovedIsNoGuessOnHomeEither() {
        val former = myCar.copy(name = "Rental", isTracked = false)

        assertTrue(current(listOf(pin(1, 100).copy(vehicle = former))).isEmpty)
    }
}

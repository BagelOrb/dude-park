package com.bagelorb.dudepark.domain.pins

import com.bagelorb.dudepark.core.model.LatLon
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.model.PinRemoval.By.CORRECTION
import com.bagelorb.dudepark.core.model.PinRemoval.By.TRIP
import com.bagelorb.dudepark.core.model.PinRemoval.By.USER
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testParkPinRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

/** The Volvo and the Fiat stand at home (0 m), and trips go to work and the shop; times are minutes. */
@Category(TestKind.Logic::class)
class VehicleSwapTest {
    private val volvo = Vehicle(1, Transport.VEHICLE, 0, "Volvo")
    private val fiat = Vehicle(2, Transport.VEHICLE, 0, "Fiat")

    private fun pin(id: Long, time: Long, north: Int, vehicle: Vehicle? = null, taken: Long? = null, by: PinRemoval.By = TRIP, kept: Long? = null) =
        ParkPin(id, time, 52.0 + north / 111_195.0, 5.0, Transport.VEHICLE, 0, taken?.let { PinRemoval(it, by) }, vehicle, kept, kept?.let { 1000 })

    private fun List<ParkPin>.swap(tapped: Long, option: SwapOption): List<ParkPin> {
        val changed = swapVehicle(this, first { it.id == tapped }, option, testParkPinRules, nowMillis = 1000).associateBy { it.id }
        return map { changed[it.id] ?: it }
    }

    private fun List<ParkPin>.swap(tapped: Long, with: Long) = swap(tapped, SwapOption.Other(first { it.id == with }))

    private val tookTheVolvo = listOf(pin(1, 10, 0, volvo, taken = 50), pin(2, 20, 30, fiat), pin(3, 70, 9000, volvo))
    private val tookTheFiat = listOf(pin(1, 10, 0, volvo, kept = 50), pin(2, 20, 30, fiat, taken = 50, by = CORRECTION), pin(3, 70, 9000, fiat))

    @Test
    fun theOtherOneDroveSoTheWrongOneComesBack() {
        assertEquals(tookTheFiat, tookTheVolvo.swap(tapped = 3, with = 2))
        assertEquals("the same, said at the other pin", tookTheFiat, tookTheVolvo.swap(tapped = 2, with = 3))
    }

    @Test
    fun swappingBackGivesWhatWas() {
        val back = tookTheFiat.swap(tapped = 3, with = 1)

        assertEquals(listOf(pin(1, 10, 0, volvo, taken = 50, by = CORRECTION), pin(2, 20, 30, fiat, kept = 50), pin(3, 70, 9000, volvo)), back)
        assertEquals(tookTheFiat, back.swap(tapped = 3, with = 2))
    }

    @Test
    fun allTripsSinceItWasTakenWronglyWereTheOtherOnes() {
        val twoTrips = listOf(pin(1, 10, 0, volvo, taken = 50), pin(2, 20, 30, fiat), pin(3, 70, 9000, volvo, taken = 90), pin(4, 110, 10, volvo))

        assertEquals(
            listOf(pin(1, 10, 0, volvo, kept = 50), pin(2, 20, 30, fiat, taken = 50, by = CORRECTION), pin(3, 70, 9000, fiat, taken = 90), pin(4, 110, 10, fiat)),
            twoTrips.swap(tapped = 4, with = 2),
        )
    }

    @Test
    fun theOtherOneWasElsewhereSoOnlyTheLastTripWasWrong() {
        val pins = listOf(pin(1, 10, 0, volvo, taken = 50), pin(2, 20, -8000, fiat), pin(3, 70, 9000, volvo, taken = 90), pin(4, 110, 20_000, volvo))

        val swapped = pins.swap(tapped = 4, with = 2)

        assertEquals(listOf(pins[0], pins[1].copy(removal = PinRemoval(90, CORRECTION)), pin(3, 70, 9000, volvo, kept = 90), pin(4, 110, 20_000, fiat)), swapped)
    }

    @Test
    fun onTheWayTheOtherOneGoesAndTheWrongOneComesBack() {
        val leaving = listOf(pin(1, 10, 0, volvo, taken = 50), pin(2, 20, 30, fiat))
        val left = listOf(pin(1, 10, 0, volvo, kept = 50), pin(2, 20, 30, fiat, taken = 50, by = CORRECTION))

        assertEquals(left, leaving.swap(tapped = 2, with = 1))
        assertEquals("and back", listOf(pin(1, 10, 0, volvo, taken = 50, by = CORRECTION), pin(2, 20, 30, fiat, kept = 50)), left.swap(tapped = 1, with = 2))
    }

    @Test
    fun aVehicleThatIsNotParkedGetsThePinAndTheWrongOneComesBack() {
        val pins = listOf(pin(1, 10, 0, volvo, taken = 50), pin(3, 70, 9000, volvo))
        val swapped = listOf(pin(1, 10, 0, volvo, kept = 50), pin(3, 70, 9000, fiat))

        assertEquals(swapped, pins.swap(tapped = 3, SwapOption.Own(fiat)))
        assertEquals("and back", listOf(pin(1, 10, 0, volvo, taken = 50, by = CORRECTION), pin(3, 70, 9000, volvo)), swapped.swap(tapped = 3, with = 1))
    }

    @Test
    fun swappingBackAfterMoreTripsGivesThemAllBack() {
        val pins = listOf(pin(1, 10, 0, volvo, kept = 50), pin(3, 70, 9000, fiat, taken = 90), pin(4, 110, 20_000, fiat))

        assertEquals(
            listOf(pin(1, 10, 0, volvo, taken = 50, by = CORRECTION), pin(3, 70, 9000, volvo, taken = 90), pin(4, 110, 20_000, volvo)),
            pins.swap(tapped = 4, with = 1),
        )
    }

    @Test
    fun whereNoTripTookAnythingTheTwoExchangeTheirVehicles() {
        val pins = listOf(pin(1, 10, 0, volvo), pin(2, 20, 30, fiat))

        assertEquals(listOf(pin(1, 10, 0, fiat), pin(2, 20, 30, volvo)), pins.swap(tapped = 1, with = 2))
    }

    @Test
    fun aGuessIsWhereMyCarStandsSoItStoodAtItsOldPlaceUntilThen() {
        val pins = listOf(pin(2, 20, 30, fiat), pin(3, 70, 9000))

        assertEquals(listOf(pin(2, 20, 30, fiat, taken = 69, by = CORRECTION), pin(3, 70, 9000, fiat).said()), pins.swap(tapped = 3, with = 2))
    }

    @Test
    fun aGuessOfANewVehicleMakesItsEarlierPlacesThoseOfTheVehicleToo() {
        val guessed = Vehicle(3, Transport.VEHICLE, 5, isOwn = false)
        val pins = listOf(pin(1, 10, 0, guessed, taken = 50), pin(3, 70, 9000, guessed))

        assertEquals(listOf(pins[0], pins[1].copy(vehicle = guessed.copy(isOwn = true), saidMillis = 1000)), pins.swap(tapped = 3, SwapOption.New))
        val made = listOf(pin(3, 70, 9000)).swap(tapped = 3, SwapOption.New).single().vehicle
        assertTrue("$made", made != null && made.isOwn && made.id < 0)
    }

    @Test
    fun aTripThatWasNotInMyCarGivesItBackAndLeavesAGuess() {
        val pins = listOf(pin(1, 10, 0, volvo, taken = 50), pin(3, 70, 9000, volvo))

        val (back, bus) = pins.swap(tapped = 3, SwapOption.NotMine)

        assertEquals(pin(1, 10, 0, volvo, kept = 50), back)
        assertEquals(null to null, bus.ownVehicle to bus.removal)
    }

    @Test
    fun aPinGivenUpWhereTheTripWentOnIsNotTheOneItTook() {
        val pins = tookTheVolvo + pin(4, 60, 5000, volvo, taken = 70)

        assertEquals(tookTheFiat, pins.swap(tapped = 3, with = 2).filter { it.id != 4L })
    }

    @Test
    fun aPinThatAnEarlierTripTookStaysGone() {
        val bus = pin(4, 200, 20_000, fiat)
        val home = pin(3, 60, 0)

        for (ended in listOf(home.copy(vehicle = volvo), home.copy(removal = PinRemoval(100, USER)), home)) {
            val pins = listOf(pin(1, 5, 9000, taken = 50), ended, bus)
            assertEquals("$ended", pins.take(2), pins.swap(tapped = 4, SwapOption.New).take(2))
        }
    }

    @Test
    fun aPinNamedBeforeTheSwapStillGivesBackWhatItsTripTook() {
        val pins = listOf(pin(1, 10, 0, taken = 50), pin(3, 70, 9000, volvo))

        assertEquals(listOf(pin(1, 10, 0, volvo, kept = 50), pin(3, 70, 9000, fiat)), pins.swap(tapped = 3, SwapOption.Own(fiat)))
    }

    @Test
    fun aPinMovedFarSinceStillGivesBackWhatItsTripReplaced() {
        val pins = listOf(pin(1, 10, 9000, volvo, taken = 70), pin(3, 70, 9100, volvo).copy(movedTo = LatLon(52.0, 5.0)))

        assertEquals(null, pins.swap(tapped = 3, SwapOption.Own(fiat))[0].removal)
    }

    @Test
    fun theVehicleOfThePinThatTheTripTookIsNotParkedTwice() {
        val pins = listOf(pin(1, 10, 0, volvo, taken = 50), pin(3, 70, 9000, fiat))

        assertEquals(listOf(pins[0], pin(3, 70, 9000, volvo)), pins.swap(tapped = 3, SwapOption.Own(volvo)))
    }

    @Test
    fun aPinTheKeeperTookBackIsNoEndOfATrip() {
        val pins = listOf(pin(1, 10, 0, volvo, taken = 50), pin(4, 60, 5000, taken = 60), pin(3, 70, 9000, volvo))

        assertEquals(50L, pins.swap(tapped = 3, SwapOption.New)[0].keptMillis)
    }

    @Test
    fun theOptionsAreMyOtherVehiclesThenANewOneAndNoneOfMine() {
        val van = Vehicle(3, Transport.VEHICLE, 0, "Van")
        val bike = Vehicle(4, Transport.BICYCLE, 0, "Gazelle")
        val nameless = pin(5, 5, 100)
        val pins = tookTheVolvo + nameless + pin(6, 4, 200)

        assertEquals(
            listOf(SwapOption.Other(pins[1]), SwapOption.Own(van), SwapOption.New, SwapOption.NotMine),
            swapOptions(pins, listOf(volvo, fiat, van, bike), pins[2]),
        )
        assertEquals(
            "a guess is none of mine already",
            listOf(SwapOption.Other(pins[2]), SwapOption.Other(pins[1]), SwapOption.Own(van), SwapOption.New),
            swapOptions(pins, listOf(volvo, fiat, van, bike), nameless),
        )
    }

    @Test
    fun oneThatIsUnderWayIsAnOptionUntilItsTripHasEnded() {
        val leaving = tookTheVolvo.dropLast(1)

        assertEquals(listOf(SwapOption.Other(leaving[0]), SwapOption.New, SwapOption.NotMine), swapOptions(leaving, listOf(volvo, fiat), leaving[1]))
        val ended = leaving + pin(3, 70, 9000)
        assertEquals(listOf(SwapOption.Own(volvo), SwapOption.New, SwapOption.NotMine), swapOptions(ended, listOf(volvo, fiat), ended[1]))
        assertEquals("a pin of the past is no longer swapped", emptyList<SwapOption>(), swapOptions(ended, listOf(volvo), ended[0]))
    }

    @Test
    fun aVehicleThatIsNotMineIsNoOption() {
        val bus = Vehicle(3, Transport.VEHICLE, 5, isOwn = false)

        assertEquals(
            listOf(SwapOption.Own(fiat), SwapOption.New, SwapOption.NotMine),
            swapOptions(listOf(pin(1, 10, 0, volvo), pin(2, 20, 5000, bus)), listOf(volvo, fiat, bus), pin(1, 10, 0, volvo)),
        )
    }

    private fun ParkPin.said() = copy(isSet = true, saidMillis = 1000)

    @Test
    fun aVehicleThatStoodElsewhereLaterStandsWhereTheUserSaysNow() {
        val fiat = Vehicle(2, Transport.VEHICLE, 0, "Fiat")
        val volvo = Vehicle(1, Transport.VEHICLE, 0, "Volvo")
        val tapped = ParkPin(1, 10, 52.0, 5.0, Transport.VEHICLE, 0, vehicle = volvo)
        val left = ParkPin(2, 70, 52.5, 5.0, Transport.VEHICLE, 0, PinRemoval(90, PinRemoval.By.TRIP), fiat)

        val changed = swapVehicle(listOf(tapped, left), tapped, SwapOption.Own(fiat), testParkPinRules, nowMillis = 1000)

        assertEquals(tapped.id, lastPinOf(changed + left, fiat.id)?.id)
    }
}

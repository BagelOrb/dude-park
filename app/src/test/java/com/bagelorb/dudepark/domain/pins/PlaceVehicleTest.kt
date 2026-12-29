package com.bagelorb.dudepark.domain.pins

import com.bagelorb.dudepark.core.model.LatLon
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.model.PinRemoval.By.CORRECTION
import com.bagelorb.dudepark.core.model.PinRemoval.By.TRIP
import com.bagelorb.dudepark.core.model.PinRemoval.By.USER
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import org.junit.Assert.assertEquals
import org.junit.Test

/** The user says where the red car stands; places are metres north. */
class PlaceVehicleTest {
    private val car = Vehicle(1, Transport.VEHICLE, 0, "Red car")

    private fun place(north: Int) = Place(52.0 + north / 111_195.0, 5.0)

    private fun pin(id: Long, time: Long, north: Int, vehicle: Vehicle? = null, transport: Transport = Transport.VEHICLE, removal: PinRemoval? = null) =
        ParkPin(id, time, place(north).latitude, 5.0, transport, 0, removal, vehicle)

    private fun List<ParkPin>.place(at: StandsAt) = placeVehicle(this, car, at, nearMeters = 100.0, nowMillis = 1000)

    private fun at(pin: ParkPin) = StandsAt(pin.timeMillis, pin.standsAt, pin, isFound = true)

    private fun ParkPin.said(kept: Long? = null) = copy(vehicle = car, isSet = true, saidMillis = 1000, keptMillis = kept)

    @Test
    fun aGuessBecomesThePinOfTheCarWhichWasAtItsOldPlaceUntilThen() {
        val pins = listOf(pin(1, 10, 0, car), pin(2, 70, 9000))

        assertEquals(listOf(pins[0].copy(removal = PinRemoval(69, CORRECTION)), pins[1].said()), pins.place(at(pins[1])))
    }

    @Test
    fun aGuessFromBeforeItsPinMeansThatThePinWasWrong() {
        val pins = listOf(pin(1, 70, 0, car), pin(2, 10, 9000))

        assertEquals(PinRemoval(1000, USER), pins.place(at(pins[1])).first().removal)
    }

    @Test
    fun aGuessOfAnotherTransportGivesWayToANewPin() {
        val guess = pin(2, 70, 9000, transport = Transport.BICYCLE)

        val (gone, placed) = listOf(guess).place(at(guess))

        assertEquals(guess.copy(removal = PinRemoval(1000, USER)), gone)
        assertEquals(listOf<Any?>(0L, 70L, Transport.VEHICLE, car, true), placed.run { listOf(id, timeMillis, transport, vehicle, isSet) })
    }

    @Test
    fun saidWhileItWasUnderWayTheTripWasWithAnother() {
        val taken = pin(1, 10, 0, car, removal = PinRemoval(50, TRIP))

        val (left, placed) = listOf(taken).place(StandsAt(1000, place(5000)))

        assertEquals(PinRemoval(50, CORRECTION), left.removal)
        assertEquals(50L to 0L, placed.keptMillis to placed.id)
    }

    @Test
    fun pointedOutWhereItHadLeftFromItNeverLeft() {
        val taken = pin(1, 10, 0, car, removal = PinRemoval(50, TRIP))
        val back = taken.copy(removal = null).said(kept = 50)

        val beside = place(30)
        assertEquals(listOf(back.copy(movedTo = LatLon(beside.latitude, beside.longitude))), listOf(taken).place(StandsAt(1000, beside)))
        assertEquals("the pin itself", listOf(back), listOf(taken).place(at(taken)))
    }

    @Test
    fun confirmingWhereItIsChangesNothingElse() {
        val pins = listOf(pin(1, 10, 0, car), pin(2, 70, 9000))

        assertEquals(listOf(pins[0].said()), pins.place(at(pins[0])))
    }
}

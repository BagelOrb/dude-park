package com.bagelorb.dudepark.domain.pins

import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.model.PinRemoval.By.CORRECTION
import com.bagelorb.dudepark.core.model.PinRemoval.By.TRIP
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.testing.TestKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.experimental.categories.Category

/** Which pins are of the same vehicle; places are metres north of home, times are minutes. */
@Category(TestKind.Logic::class)
class VehicleLinksTest {
    private val volvo = Vehicle(1, Transport.VEHICLE, 0, "Volvo")
    private val fiat = Vehicle(2, Transport.VEHICLE, 1, "Fiat")

    private fun pin(id: Long, time: Long, north: Int, vehicle: Vehicle? = null, taken: Long? = null, by: PinRemoval.By = TRIP) =
        ParkPin(id, time, 52.0 + north / 111_195.0, 5.0, Transport.VEHICLE, 0, taken?.let { PinRemoval(it, by) }, vehicle)

    private fun linksOf(vararg pins: ParkPin) = vehicleLinks(pins.toList(), pins.mapNotNull { it.vehicle }.distinct(), reachMeters = 500.0)

    private fun idsOf(vararg pins: ParkPin) = linksOf(*pins).map { it.vehicle.id to it.pinIds }

    @Test
    fun theParkingsThatTripsConnectAreOfOneNewVehicleThatNothingIsKnownAbout() {
        val link = linksOf(pin(1, 10, 0, taken = 50), pin(2, 70, 9000, taken = 90), pin(3, 110, 0)).single()

        assertEquals(setOf(1L, 2L, 3L), link.pinIds)
        assertEquals(Vehicle(0, Transport.VEHICLE, 10, isTracked = false), link.vehicle)
    }

    @Test
    fun theParkingsBeforeAndAfterTheNamedOneAreOfThatVehicle() {
        assertEquals(listOf(1L to setOf(1L, 3L)), idsOf(pin(1, 10, 0, taken = 50), pin(2, 70, 9000, volvo, taken = 90), pin(3, 110, 0)))
        assertEquals(listOf(1L to setOf(1L, 2L)), idsOf(pin(1, 10, 0, taken = 50), pin(2, 70, 9000, taken = 90), pin(3, 110, 0, volvo)))
    }

    @Test
    fun aParkingBetweenTwoVehiclesGoesWithTheEarlier() {
        assertEquals(listOf(1L to setOf(2L)), idsOf(pin(1, 10, 0, volvo, taken = 50), pin(2, 70, 9000, taken = 90), pin(3, 110, 0, fiat)))
    }

    @Test
    fun aPinOfWhichTheUserSaidThatItIsOfNoneIsNotConnected() {
        val said = pin(2, 70, 9000, taken = 90).copy(tripSaidMillis = 200)

        val links = linksOf(pin(1, 10, 0, volvo, taken = 50), said, pin(3, 110, 0, fiat))

        assertEquals(listOf(0L to setOf(2L)), links.map { it.vehicle.id to it.pinIds })
    }

    @Test
    fun whatNoTripConnectsIsOfAnotherVehicle() {
        val links = linksOf(pin(1, 10, 0), pin(2, 70, 9000))

        assertEquals(listOf(setOf(1L), setOf(2L)), links.map { it.pinIds })
    }

    @Test
    fun aPinThatATripReplacedWhereItArrivedIsOfTheSameVehicleUnlessTheUserSaidOtherwise() {
        // The car stood at home during a bus trip away and back, which the app took for the car's.
        val bus = pin(2, 70, 9000, taken = 90)
        assertEquals(listOf(setOf(1L, 2L, 3L)), linksOf(pin(1, 10, 0, taken = 110), bus, pin(3, 110, 20)).map { it.pinIds })
        assertEquals(listOf(setOf(1L), setOf(2L, 3L)), linksOf(pin(1, 10, 0, taken = 110, by = CORRECTION), bus, pin(3, 110, 20)).map { it.pinIds })
    }

    @Test
    fun whatTheUserSaidAnotherOneReplacedIsNotOfThatOne() {
        val replaced = pin(1, 10, 9000, taken = 70, by = CORRECTION)

        assertEquals(listOf(setOf(1L)), linksOf(replaced, pin(2, 20, 0), pin(3, 70, 9000, volvo)).filter { 1L in it.pinIds }.map { it.pinIds })
        assertEquals(emptyList<Long>(), idsOf(replaced, pin(2, 20, 0), pin(3, 70, 9000, volvo)).filter { 1L in it.second }.map { it.first }.filter { it != 0L })
    }

    @Test
    fun twoUntrackedVehiclesThatTurnOutToBeOneAreJoinedButATrackedOneIsNot() {
        val car = Vehicle(3, Transport.VEHICLE, 10, isTracked = false)
        val away = Vehicle(4, Transport.VEHICLE, 70, isTracked = false)
        val bus = pin(3, 70, 9000, away, taken = 90)
        val home = pin(4, 110, 20)

        assertEquals(listOf(3L to setOf(3L, 4L)), idsOf(pin(1, 5, 5000, car, taken = 7), pin(2, 10, 0, car, taken = 110), bus, home))
        assertEquals(listOf(4L to setOf(4L)), idsOf(pin(2, 10, 0, volvo, taken = 110), bus, home))
    }

    @Test
    fun aCarAndABicycleAreNeverTheSame() {
        val bicycle = pin(2, 70, 9000).copy(transport = Transport.BICYCLE)

        assertEquals(setOf(Transport.VEHICLE, Transport.BICYCLE), linksOf(pin(1, 10, 0, taken = 50), bicycle).map { it.vehicle.transport }.toSet())
    }

    @Test
    fun noTwoVehiclesOfATransportHaveTheSameMomentByWhichARestoreKnowsThem() {
        val links = linksOf(pin(1, 1, 0), pin(2, 1, 9000), pin(3, 5, 0, fiat))

        assertEquals(listOf(2L, 3L), links.map { it.vehicle.createdMillis })
        assertFalse(links.any { it.vehicle.isTracked })
    }

    @Test
    fun pinsThatHaveOneAreLeftAlone() {
        assertEquals(emptyList<VehicleLink>(), linksOf(pin(1, 10, 0, volvo, taken = 50), pin(2, 70, 9000, fiat)))
    }
}

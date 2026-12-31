package com.bagelorb.dudepark.feature.map.parkings

import androidx.lifecycle.SavedStateHandle
import com.bagelorb.dudepark.core.data.OwnData
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.parkings.ParkingDetails
import com.bagelorb.dudepark.core.parkings.ParkingFinder
import com.bagelorb.dudepark.core.parkings.StoredParkingActions
import com.bagelorb.dudepark.core.settings.parkPinRulesOf
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeClassCorrectionRepository
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeParkPinRepository
import com.bagelorb.dudepark.core.testing.FakeParkingMarkRepository
import com.bagelorb.dudepark.core.testing.FakeParkingPhotoRepository
import com.bagelorb.dudepark.core.testing.FakeVehicleRepository
import com.bagelorb.dudepark.core.testing.SimulatedLog
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import com.bagelorb.dudepark.core.vehicles.VehicleActions
import com.bagelorb.dudepark.domain.parkings.Parking
import com.bagelorb.dudepark.domain.parkings.ParkingSource
import com.bagelorb.dudepark.domain.pins.Place
import java.time.Duration
import kotlinx.coroutines.Dispatchers

/** A phone that drove 6 km east, stopped, drove on to 12 km east and walked away, with everything the parking screens need. */
internal class ParkingDay(start: java.time.Instant = java.time.Instant.parse("2026-01-01T10:00:00Z")) {
    val log = SimulatedLog(start).apply { stay(20).drive(10).stay(20).drive(10).walk(5).stay(30) }
    val locs = FakeLocRepository()
    val estimates = FakeActivityEstimateRepository()
    val vehicles = FakeVehicleRepository()
    val pins = FakeParkPinRepository(vehicles)
    val settings = testSettingsRepository()
    val clock = TestClock(log.now)
    val marks = FakeParkingMarkRepository(clock::millis)
    val finder = ParkingFinder(OwnData(locs, estimates, marks, settings, FakeClassCorrectionRepository()), pins, vehicles, clock, Dispatchers.Unconfined)
    val photos = FakeParkingPhotoRepository()
    val details = ParkingDetails(pins, marks, photos) {}
    val vehicleActions = VehicleActions(vehicles, pins, { parkPinRulesOf(settings.settings.value) }, clock) {}
    val actions = StoredParkingActions(vehicleActions, pins, photos, details) {}

    suspend fun record() {
        log.locs.forEach { locs.save(it) }
        log.estimates.forEach { estimates.save(it) }
    }

    /** The phone goes on by car from where it is; all that is recorded comes in now. */
    suspend fun driveOn(minutes: Int) {
        val (locsBefore, estimatesBefore) = log.locs.size to log.estimates.size
        log.drive(minutes)
        clock.advance(Duration.ofMinutes(minutes.toLong()))
        log.estimates.drop(estimatesBefore).forEach { estimates.save(it) }
        log.locs.drop(locsBefore).forEach { locs.save(it) }
    }

    /** The pin at the end of the last drive. */
    fun addPin(id: Long = 1, east: Double = 12_000.0, transport: Transport = Transport.VEHICLE, minutesAgo: Long = 35, vehicle: Vehicle? = null) {
        val time = log.now.minus(Duration.ofMinutes(minutesAgo)).toEpochMilli()
        pins.addPin(ParkPin(id, time, SimulatedLog.latitudeOf(0.0), SimulatedLog.longitudeOf(east), transport, createdMillis = 0, vehicle = vehicle))
    }

    fun homeViewModel(saved: SavedStateHandle = SavedStateHandle()) =
        HomeViewModel(finder, actions, vehicleActions, locs.observeLatest(), settings, clock, saved)

    /** A red car, whose parking is the newest, and a van. */
    suspend fun twoTracked() {
        vehicles.add(Vehicle(0, Transport.VEHICLE, 0, "Red car"))
        vehicles.add(Vehicle(0, Transport.VEHICLE, 1, "Van"))
        val (car, van) = vehicles.stored
        addPin(1, east = 0.0, vehicle = car)
        addPin(2, east = 6_000.0, minutesAgo = 50, vehicle = van)
    }
}

/** The rules by default: a ring starts at 10 m, and the map becomes four times its radius wide. */
internal val testRingRules = ringRulesOf(testSettingsRepository().settings.value)

/** A place where a ride ended. */
internal fun ride(): Parking {
    val source = ParkingSource.RideEnd(Transport.VEHICLE, 1_000, Place(52.1, 5.1))
    return Parking(source, source.timeMillis, source.place, source.transport)
}

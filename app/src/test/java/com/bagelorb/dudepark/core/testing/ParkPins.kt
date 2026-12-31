package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.data.ClassCorrectionRepository
import com.bagelorb.dudepark.core.data.LocRepository
import com.bagelorb.dudepark.core.data.OwnData
import com.bagelorb.dudepark.core.data.ParkPinRepository
import com.bagelorb.dudepark.core.data.ParkingMarkRepository
import com.bagelorb.dudepark.core.model.LatLon
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.pins.ParkPinKeeper
import com.bagelorb.dudepark.core.pins.RestoredPins
import com.bagelorb.dudepark.core.settings.SettingsRepository
import com.bagelorb.dudepark.core.settings.parkPinRulesOf
import com.bagelorb.dudepark.domain.pins.ParkPinRules
import com.bagelorb.dudepark.domain.pins.PinChanges
import com.bagelorb.dudepark.domain.pins.vehicleLinks
import java.time.Clock
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** In-memory [ParkPinRepository] for tests of code that uses the pins (the real one is tested on Room); ids count up from 1. */
class FakeParkPinRepository(
    private val vehicles: FakeVehicleRepository = FakeVehicleRepository(),
    private val clock: Clock = TestClock(),
) : ParkPinRepository {
    override suspend fun move(id: Long, place: LatLon) = edit(id) {
        it.copy(movedTo = place.takeIf { to -> to != LatLon(it.latitude, it.longitude, it.accuracyMeters) }, saidMillis = if (it.removal == null) clock.millis() else it.saidMillis)
    }

    override suspend fun setNote(id: Long, note: String?) = edit(id) { it.copy(note = note?.takeIf(String::isNotBlank)) }

    private fun edit(id: Long, change: (ParkPin) -> ParkPin): Boolean {
        if (stored.none { it.id == id }) return false
        pins.update { all -> all.map { if (it.id == id) change(it) else it } }
        return true
    }

    private val pins = MutableStateFlow<List<ParkPin>>(emptyList())

    /** Every pin, the removed ones too. */
    val stored: List<ParkPin> get() = withVehicles(pins.value, vehicles.stored)

    /** Each with its vehicle as it is now; one that was only given with a pin stays as given. */
    private fun withVehicles(pins: List<ParkPin>, vehicles: List<Vehicle>) =
        pins.map { pin -> pin.copy(vehicle = vehicles.firstOrNull { it.id == pin.vehicle?.id } ?: pin.vehicle) }
    val parked: List<ParkPin> get() = stored.filter { it.removal == null }.sortedBy { it.timeMillis }

    /** Stores a pin exactly as given, id included. */
    fun addPin(pin: ParkPin) = pins.update { it + pin }

    override fun observeParked(): Flow<List<ParkPin>> = observeAll().map { all -> all.filter { it.removal == null } }

    override fun observeAll(): Flow<List<ParkPin>> = combine(pins, vehicles.observeAll(), ::withVehicles)

    override suspend fun parkedOrSince(fromMillis: Long) = stored.filter { pin -> pin.timeMillis >= fromMillis || pin.removal.let { it == null || it.atMillis >= fromMillis } }

    private val notByUser = PinRemoval.By.entries - PinRemoval.By.USER

    override suspend fun apply(changes: PinChanges): List<Long> {
        changes.vehicles.forEach { (id, vehicleId) -> setTrackedVehicle(id, vehicleId) }
        changes.removed.forEach { (id, at) -> (listOf(null) + notByUser).firstOrNull { change(id, from = it, to = PinRemoval(at, PinRemoval.By.TRIP)) } }
        changes.restored.forEach { id -> notByUser.forEach { change(id, from = it, to = null) } }
        return changes.added.map { new ->
            val removal = new.takenMillis?.let { PinRemoval(it, PinRemoval.By.TRIP) }
            val vehicle = (vehicles.stored + stored.mapNotNull { it.vehicle }).firstOrNull { it.id == new.vehicleId }
            val id = stored.size + 1L
            addPin(ParkPin(id, new.timeMillis, new.place.latitude, new.place.longitude, new.transport, createdMillis = 0, removal, vehicle, accuracyMeters = new.place.accuracyMeters))
            id
        }
    }

    override suspend fun linkVehicles(reachMeters: Double) = vehicleLinks(stored, vehicles.stored, reachMeters).forEach { link ->
        val id = link.vehicle.id.takeIf { it != 0L } ?: vehicles.add(link.vehicle)
        val merged = stored.filter { it.id in link.pinIds }.mapNotNull { it.vehicle }.distinct()
        link.pinIds.forEach { setVehicle(it, id) }
        merged.forEach { vehicles.delete(it.id) }
    }

    /** As the real one, it leaves the other pins of an unknown vehicle without one. */
    private suspend fun setTrackedVehicle(id: Long, vehicleId: Long) {
        val unknown = stored.firstOrNull { it.id == id }?.vehicle?.takeIf { !it.isTracked && !it.isFormer }
        if (unknown != null) {
            pins.update { all -> all.map { if (it.vehicle?.id == unknown.id) it.copy(vehicle = null) else it } }
            vehicles.delete(unknown.id)
        }
        setVehicle(id, vehicleId)
    }

    private fun setVehicle(id: Long, vehicleId: Long) = pins.update { all ->
        val vehicle = (vehicles.stored + all.mapNotNull { it.vehicle }).firstOrNull { it.id == vehicleId }
        all.map { pin -> if (pin.id == id) pin.copy(vehicle = vehicle) else pin }
    }

    override suspend fun claim(id: Long): Boolean {
        val vehicle = stored.firstOrNull { it.id == id }?.vehicle?.takeIf { !it.isTracked && !it.isFormer } ?: return false
        pins.update { all -> all.map { if (it.id == id && it.removal == null) it.copy(saidMillis = clock.millis()) else it } }
        return vehicles.update(vehicle.copy(isTracked = true))
    }

    override suspend fun replace(before: List<ParkPin>, after: List<ParkPin>, known: Set<Long>): List<ParkPin>? {
        fun ParkPin.row() = copy(vehicle = null, movedTo = null, note = null, saidMillis = null, hasPhoto = false) to vehicle?.id
        if (!stored.map { it.row() }.containsAll(before.map { it.row() })) return null
        if (stored.any { pin -> pin.id !in known && before.any { it.transport == pin.transport } }) return null
        val made = after.mapNotNull { it.vehicle }.filter { it.id < 0 }.distinct().associate { it.id to it.copy(id = vehicles.add(it)) }
        after.mapNotNull { it.vehicle }.distinct().forEach { given ->
            val vehicle = vehicles.stored.firstOrNull { it.id == given.id } ?: return@forEach
            val isPlain = vehicle == Vehicle(vehicle.id, vehicle.transport, vehicle.createdMillis, isTracked = vehicle.isTracked)
            vehicles.update(vehicle.copy(isTracked = given.isTracked || !isPlain))
        }
        var lastId = stored.maxOfOrNull { it.id } ?: 0
        val now = after.map { pin -> pin.copy(id = if (pin.id == 0L) ++lastId else pin.id, vehicle = made[pin.vehicle?.id] ?: pin.vehicle) }
        pins.update { all ->
            val gone = before.map { it.id } - now.map { it.id }.toSet()
            val added = now.filter { pin -> before.none { it.id == pin.id } }
            all.filter { it.id !in gone }.map { pin ->
                now.firstOrNull { it.id == pin.id }?.withDetailsOf(pin, expected = before.first { it.id == pin.id }) ?: pin
            } + added
        }
        return now
    }

    override suspend fun remove(id: Long) = change(id, from = null, to = PinRemoval(1, PinRemoval.By.USER))

    override suspend fun putBack(id: Long) = change(id, from = PinRemoval.By.USER, to = null)

    private fun change(id: Long, from: PinRemoval.By?, to: PinRemoval?): Boolean {
        val pin = pins.value.firstOrNull { it.id == id && it.removal?.by == from } ?: return false
        pins.update { all -> all.map { if (it === pin) pin.copy(removal = to) else it } }
        return true
    }
}

/** The rules by default. */
val testParkPinRules: ParkPinRules = parkPinRulesOf(testSettingsRepository().settings.value)

/** A [ParkPinKeeper] whose looks run at once on the calling thread and fails a test that makes it log an error. */
fun testParkPinKeeper(
    locs: LocRepository = FakeLocRepository(),
    estimates: ActivityEstimateRepository = FakeActivityEstimateRepository(),
    pins: ParkPinRepository = FakeParkPinRepository(),
    settings: SettingsRepository = testSettingsRepository(),
    clock: Clock = TestClock(),
    marks: ParkingMarkRepository = NoParkingMarks,
    corrections: ClassCorrectionRepository = FakeClassCorrectionRepository(),
    onNewPins: suspend (Set<Long>) -> Unit = {},
    restored: RestoredPins = RestoredPins.None,
    log: (String, Throwable) -> Unit = { message, error -> throw AssertionError(message, error) },
) = ParkPinKeeper(OwnData(locs, estimates, marks, settings, corrections), pins, clock, CoroutineScope(SupervisorJob() + Dispatchers.Unconfined), Dispatchers.Unconfined, onNewPins, restored, log)

private fun ParkPin.withDetailsOf(stored: ParkPin, expected: ParkPin) = copy(
    movedTo = if (stored.movedTo == expected.movedTo) movedTo else stored.movedTo,
    note = if (stored.note == expected.note) note else stored.note,
    saidMillis = if (stored.saidMillis == expected.saidMillis) saidMillis else stored.saidMillis,
    hasPhoto = stored.hasPhoto,
)

package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.data.LocRepository
import com.bagelorb.dudepark.core.data.OwnData
import com.bagelorb.dudepark.core.data.ParkPinRepository
import com.bagelorb.dudepark.core.data.ParkingMarkRepository
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.pins.ParkPinKeeper
import com.bagelorb.dudepark.core.settings.SettingsRepository
import com.bagelorb.dudepark.domain.pins.PinChanges
import java.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** In-memory [ParkPinRepository] for tests of code that uses the pins (the real one is tested on Room); ids count up from 1. */
class FakeParkPinRepository : ParkPinRepository {
    private val pins = MutableStateFlow<List<ParkPin>>(emptyList())

    /** Every pin, the removed ones too. */
    val stored: List<ParkPin> get() = pins.value
    val parked: List<ParkPin> get() = stored.filter { it.removal == null }.sortedBy { it.timeMillis }

    /** Stores a pin exactly as given, id included. */
    fun addPin(pin: ParkPin) = pins.update { it + pin }

    override fun observeParked(): Flow<List<ParkPin>> = pins.map { all -> all.filter { it.removal == null } }

    override fun observeAll(): Flow<List<ParkPin>> = pins

    override suspend fun parkedOrSince(fromMillis: Long) = stored.filter { pin -> pin.timeMillis >= fromMillis || pin.removal.let { it == null || it.atMillis >= fromMillis } }

    override suspend fun apply(changes: PinChanges) {
        changes.removed.forEach { (id, at) -> change(id, from = null, to = PinRemoval(at, PinRemoval.By.TRIP)) }
        changes.restored.forEach { change(it, from = PinRemoval.By.TRIP, to = null) }
        changes.added.forEach { new ->
            val removal = new.takenMillis?.let { PinRemoval(it, PinRemoval.By.TRIP) }
            addPin(ParkPin(stored.size + 1L, new.timeMillis, new.place.latitude, new.place.longitude, new.transport, createdMillis = 0, removal))
        }
    }

    override suspend fun remove(id: Long) = change(id, from = null, to = PinRemoval(1, PinRemoval.By.USER))

    override suspend fun putBack(id: Long) = change(id, from = PinRemoval.By.USER, to = null)

    private fun change(id: Long, from: PinRemoval.By?, to: PinRemoval?): Boolean {
        val pin = stored.firstOrNull { it.id == id && it.removal?.by == from } ?: return false
        pins.update { all -> all.map { if (it === pin) pin.copy(removal = to) else it } }
        return true
    }
}

/** A [ParkPinKeeper] whose looks run at once on the calling thread and fails a test that makes it log an error. */
fun testParkPinKeeper(
    locs: LocRepository = FakeLocRepository(),
    estimates: ActivityEstimateRepository = FakeActivityEstimateRepository(),
    pins: ParkPinRepository = FakeParkPinRepository(),
    settings: SettingsRepository = testSettingsRepository(),
    clock: Clock = TestClock(),
    marks: ParkingMarkRepository = NoParkingMarks,
    log: (String, Throwable) -> Unit = { message, error -> throw AssertionError(message, error) },
) = ParkPinKeeper(OwnData(locs, estimates, marks, settings), pins, clock, CoroutineScope(SupervisorJob() + Dispatchers.Unconfined), Dispatchers.Unconfined, log)

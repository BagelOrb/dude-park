package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.data.LocRepository
import com.bagelorb.dudepark.core.data.ParkPinRepository
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.pins.ParkPinKeeper
import com.bagelorb.dudepark.core.settings.SettingsAccess
import com.bagelorb.dudepark.domain.pins.PinChanges
import java.time.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** In-memory [ParkPinRepository] for tests of code that uses the pins (the real one is tested on Room); ids count up from 1. */
class FakeParkPinRepository : ParkPinRepository {
    private val pins = MutableStateFlow<List<ParkPin>>(emptyList())

    /** Every pin, the removed ones too. */
    val stored: List<ParkPin> get() = pins.value
    val parked: List<ParkPin> get() = stored.filter { it.removedMillis == null }

    /** Stores a pin exactly as given, id included. */
    fun addPin(pin: ParkPin) = pins.update { it + pin }

    override fun observeParked(): Flow<List<ParkPin>> = pins.map { all -> all.filter { it.removedMillis == null } }

    override suspend fun parkedOrSince(fromMillis: Long) = stored.filter { it.removedMillis == null || it.timeMillis >= fromMillis }

    override suspend fun apply(changes: PinChanges) {
        changes.removed.forEach { remove(it) }
        changes.added.forEach { new ->
            addPin(ParkPin(stored.size + 1L, new.timeMillis, new.place.latitude, new.place.longitude, new.transport, createdMillis = 0))
        }
    }

    override suspend fun remove(id: Long) = change(id, wasRemoved = false, removedMillis = 1)

    override suspend fun putBack(id: Long) = change(id, wasRemoved = true, removedMillis = null)

    private fun change(id: Long, wasRemoved: Boolean, removedMillis: Long?): Boolean {
        val pin = stored.firstOrNull { it.id == id && (it.removedMillis != null) == wasRemoved } ?: return false
        pins.update { all -> all.map { if (it === pin) pin.copy(removedMillis = removedMillis) else it } }
        return true
    }
}

/** A [ParkPinKeeper] that works on the calling thread and fails a test that makes it log an error. */
fun testParkPinKeeper(
    locs: LocRepository = FakeLocRepository(),
    estimates: ActivityEstimateRepository = FakeActivityEstimateRepository(),
    pins: ParkPinRepository = FakeParkPinRepository(),
    settings: SettingsAccess = testSettingsRepository(),
    clock: Clock = TestClock(),
    log: (String, Throwable) -> Unit = { message, error -> throw AssertionError(message, error) },
) = ParkPinKeeper(locs, estimates, pins, settings, clock, Dispatchers.Unconfined, log)

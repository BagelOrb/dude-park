package com.bagelorb.dudepark.core.vehicles

import com.bagelorb.dudepark.core.data.ParkPinRepository
import com.bagelorb.dudepark.core.data.VehicleRepository
import com.bagelorb.dudepark.core.model.Vehicle
import java.time.Clock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * What the user says about the car or bicycle at a park pin, stored in [vehicles] and [parkPins]. A pin gets a vehicle when something is
 * first said about it. [afterEdit] is told about every change, so it can back the database up.
 */
class VehicleActions(
    private val vehicles: VehicleRepository,
    private val parkPins: ParkPinRepository,
    private val clock: Clock,
    private val afterEdit: () -> Unit,
) {
    /** One at a time, or two quick first changes would each make a vehicle. */
    private val editing = Mutex()

    /** Changes the vehicle at the pin with [pinId], wherever else it stands or stood too; does nothing when that pin is gone. */
    suspend fun edit(pinId: Long, change: (Vehicle) -> Vehicle) = editing.withLock {
        val pin = parkPins.observeAll().first().firstOrNull { it.id == pinId } ?: return@withLock
        val known = pin.vehicle
        val changed = change(known ?: Vehicle(0, pin.transport, clock.millis()))
        if (changed == known) return@withLock
        val isStored = if (known == null) parkPins.giveVehicle(pinId, changed) else vehicles.update(changed)
        if (isStored) afterEdit()
    }
}

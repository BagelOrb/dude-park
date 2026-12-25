package com.bagelorb.dudepark.core.data

import com.bagelorb.dudepark.core.database.ParkPinDao
import com.bagelorb.dudepark.core.database.ParkPinEntity
import com.bagelorb.dudepark.core.database.toEntity
import com.bagelorb.dudepark.core.database.toModel
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.domain.pins.PinChanges
import java.time.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** The park pins as the screens see and edit them. */
interface ParkedPins {
    /** The pins that are there now, oldest first, whatever their age; emits again on each change. */
    fun observeParked(): Flow<List<ParkPin>>

    /** The user takes the pin away; false if it wasn't there. */
    suspend fun remove(id: Long): Boolean

    /** Takes [remove] back; false if there is nothing to take back. */
    suspend fun putBack(id: Long): Boolean
}

/** The stored park pins. A removed one stays stored, so that the trip it came from isn't given another. */
interface ParkPinRepository : ParkedPins {
    /** Every pin there ever was, the removed ones among them, oldest first; emits again on each change. */
    fun observeAll(): Flow<List<ParkPin>>

    /** The pins that are there now and the removed ones set or removed at [fromMillis] or later, oldest first. */
    suspend fun parkedOrSince(fromMillis: Long): List<ParkPin>

    /** Stores [changes], all or none. */
    suspend fun apply(changes: PinChanges)
}

class RoomParkPinRepository(private val dao: ParkPinDao, private val clock: Clock) : ParkPinRepository {
    override fun observeParked(): Flow<List<ParkPin>> = dao.observeParked().map { rows -> rows.map(ParkPinEntity::toModel) }

    override fun observeAll(): Flow<List<ParkPin>> = dao.observeAll().map { rows -> rows.map(ParkPinEntity::toModel) }

    override suspend fun parkedOrSince(fromMillis: Long): List<ParkPin> = dao.parkedOrSince(fromMillis).map(ParkPinEntity::toModel)

    override suspend fun apply(changes: PinChanges) {
        val now = clock.millis()
        val added = changes.added.map { new ->
            val removal = new.takenMillis?.let { PinRemoval(it, PinRemoval.By.TRIP) }
            ParkPin(0, new.timeMillis, new.place.latitude, new.place.longitude, new.transport, now, removal)
        }
        dao.change(changes.removed, changes.restored, added.map(ParkPin::toEntity), PinRemoval.By.TRIP.name)
    }

    override suspend fun remove(id: Long): Boolean = dao.remove(id, clock.millis(), PinRemoval.By.USER.name) > 0

    override suspend fun putBack(id: Long): Boolean = dao.putBack(id, PinRemoval.By.USER.name) > 0
}

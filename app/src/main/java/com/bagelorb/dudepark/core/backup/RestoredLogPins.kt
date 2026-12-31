package com.bagelorb.dudepark.core.backup

import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.database.ParkPinEntity
import com.bagelorb.dudepark.core.pins.RestoredPins
import java.time.Instant
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Remembers in [store] what the keeper made of a restored log. The log of a full copy can end halfway a drive, and then the keeper parks
 * the car there. That is no more than a guess from that copy, so a newer copy that is restored later must be able to correct it
 * ([RestoreMerge]).
 */
class RestoredLogPins(private val live: DudeParkDatabase, private val store: RestoredRowsStore) : RestoredPins {
    override val knownUntil: Instant? get() = store.current.pinsKnownUntil

    override suspend fun follow(since: Instant, look: suspend () -> Boolean): Unit = store.changing.withLock {
        val logUntil = store.current.logUntil
        if (logUntil == null || logUntil < since) {
            look()
        } else {
            val before = live.parkPinDao().getAll().associateBy { it.id }
            val untouched = untouchedOf(before.values)
            // Of a look that was cut short nothing is remembered: then what it changed stays, as if it were the user's.
            val isForUser = look()
            if (!isForUser) withContext(NonCancellable) { remember(before, untouched, logUntil) }
        }
    }

    /** The restored pins that nobody changed since. */
    private suspend fun untouchedOf(pins: Collection<ParkPinEntity>): Map<Long, RowOrigin> {
        val tracked = live.trackedVehicles()
        val origins = store.current.origins
        return pins.mapNotNull { pin ->
            origins[RowKey(RowKey.Kind.PIN, pin.id)]?.takeIf { it.digest == digestOf(pin, tracked) }?.let { pin.id to it }
        }.toMap()
    }

    private suspend fun remember(before: Map<Long, ParkPinEntity>, untouched: Map<Long, RowOrigin>, logUntil: Instant) {
        val tracked = live.trackedVehicles()
        val origins = store.current.origins.toMutableMap()
        live.parkPinDao().getAll().forEach { pin ->
            val was = before[pin.id]
            val asOf = when {
                was == null -> logUntil.takeIf { pin.isFromTripUntil(it) }?.also {
                    origins[RowKey(RowKey.Kind.PIN_OF_LOG, pin.id)] = RowOrigin(it, digest = "-")
                }
                pin != was && pin.isDecidedOtherwiseThan(was, logUntil) -> untouched[pin.id]?.asOf?.also {
                    origins[RowKey(RowKey.Kind.PIN_CHANGED_BY_LOG, pin.id)] = RowOrigin(it, digest = "-")
                }
                else -> null
            }
            if (asOf != null) origins[RowKey(RowKey.Kind.PIN, pin.id)] = RowOrigin(asOf, digestOf(pin, tracked))
        }
        if (origins != store.current.origins) store.save(store.current.copy(origins = origins))
    }

    private fun ParkPinEntity.isFromTripUntil(end: Instant) =
        timeMillis <= end.toEpochMilli() && !setByHand && saidMillis == null && note == null && movedLat == null

    /** Whether only the trips of a log until [end] made it something else than it [was], and not the user or a later trip. */
    private fun ParkPinEntity.isDecidedOtherwiseThan(was: ParkPinEntity, end: Instant) =
        copy(removedMillis = was.removedMillis, removedBy = was.removedBy, vehicleId = was.vehicleId) == was &&
            listOfNotNull(removedMillis, was.removedMillis).all { it <= end.toEpochMilli() }
}

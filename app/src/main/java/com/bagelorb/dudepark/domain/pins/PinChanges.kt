package com.bagelorb.dudepark.domain.pins

import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.Transport

data class NewPin(val transport: Transport, val timeMillis: Long, val place: Place)

/** The ids of the stored pins to remove, and the pins to add. */
data class PinChanges(val removed: Set<Long>, val added: List<NewPin>) {
    val isEmpty: Boolean get() = removed.isEmpty() && added.isEmpty()
}

/**
 * What the [trips] (oldest first) change about the stored [pins], which include the removed ones: those tell which trips already had
 * their pin. So the same trips give no more changes once these are stored.
 */
fun pinChanges(pins: List<ParkPin>, trips: List<Trip>, rules: ParkPinRules): PinChanges {
    val removed = mutableSetOf<Long>()
    val added = mutableListOf<NewPin>()
    for (transport in Transport.entries) {
        val stored = pins.filter { it.transport == transport }
        val fresh = mutableListOf<NewPin>()

        fun remove(gone: (timeMillis: Long, place: Place) -> Boolean) {
            val parked = stored.filter { it.removedMillis == null }
            parked.filter { gone(it.timeMillis, Place(it.latitude, it.longitude)) }.mapTo(removed) { it.id }
            fresh.removeAll { gone(it.timeMillis, it.place) }
        }

        for (trip in trips.filter { it.transport == transport }) {
            val wentOnAfter = trip.endMillis - rules.minStop.toMillis()
            remove { time, _ -> time > trip.startMillis && time < wentOnAfter }
            trip.start?.let { start ->
                remove { time, place -> time <= trip.startMillis && metersBetween(place, start) <= rules.nearMeters }
            }
            if (!trip.ended || stored.any { Math.abs(it.timeMillis - trip.endMillis) <= rules.minStop.toMillis() }) continue
            remove { time, place -> time <= trip.endMillis && metersBetween(place, trip.end) <= rules.nearMeters }
            fresh += NewPin(transport, trip.endMillis, trip.end)
        }
        added += fresh
    }
    return PinChanges(removed, added)
}

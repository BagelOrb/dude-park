package com.bagelorb.dudepark.domain.history

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.model.isGuess
import com.bagelorb.dudepark.domain.pins.ParkPinRules
import com.bagelorb.dudepark.domain.pins.pinOfTrip

/** Which trips the history has, by what they were with. */
sealed interface OfVehicle {
    data object Any : OfVehicle

    /** Those that nobody has told the vehicle of, and that no pin of a tracked one tells about. */
    data object None : OfVehicle

    data class One(val id: Long) : OfVehicle
}

/**
 * What the history has: the trips [of] a vehicle or of any, and walking or standing still if [also] asked for, whatever the vehicle. The
 * item with the key [kept] stays in it, as it is what the user is changing.
 */
data class HistoryFilter(val of: OfVehicle, val also: Set<ActivityClass> = emptySet(), val kept: String? = null)

/** An [item] and the parking [pin] that its trip left, if any. */
data class HistoryEntry(val item: HistoryItem, val pin: ParkPin?) {
    /** What the trip was with, as far as anybody said; null for a guess. */
    val vehicle: Vehicle? get() = pin?.vehicle?.takeUnless { it.isGuess }
}

/** The [items] that [filter] asks for, each with its pin among the [pins]. */
fun historyEntries(items: List<HistoryItem>, pins: List<ParkPin>, filter: HistoryFilter, rules: ParkPinRules): List<HistoryEntry> =
    items.map { item -> HistoryEntry(item, item.trip?.let { pinOfTrip(pins, it, rules) }) }.filter { entry ->
        entry.item.key == filter.kept || if (entry.item.trip == null) {
            entry.item.activityClass in filter.also
        } else {
            when (val of = filter.of) {
                OfVehicle.Any -> true
                OfVehicle.None -> entry.vehicle == null
                is OfVehicle.One -> entry.pin?.vehicle?.id == of.id
            }
        }
    }

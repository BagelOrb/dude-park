package com.bagelorb.dudepark.domain.pins

import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.model.Vehicle

/** What the user can say it was instead of what a pin says. */
sealed interface SwapOption {
    /** What the other [pin] is of. A trip took that pin when it [isUnderWay], and hasn't left it anywhere yet. */
    data class Other(val pin: ParkPin) : SwapOption {
        val isUnderWay: Boolean get() = pin.removal != null
    }

    /** A vehicle that is neither parked nor under way. */
    data class Known(val vehicle: Vehicle) : SwapOption

    data object New : SwapOption
}

/**
 * What the [tapped] pin can be of instead: what the other [pins] of its transport are of, as the home screen shows them, the one that is
 * under way, the other known [vehicles], and a new one. Nothing for a pin that is gone.
 */
fun swapOptions(pins: List<ParkPin>, vehicles: List<Vehicle>, tapped: ParkPin): List<SwapOption> {
    if (tapped.removal != null) return emptyList()
    val others = pins.filter { it.transport == tapped.transport && it.id != tapped.id }
    val parked = others.filter { it.removal == null && (it.knownVehicle == null || it.knownVehicle?.id != tapped.knownVehicle?.id) }
        .sortedByDescending { it.timeMillis }.distinctBy { it.knownVehicle?.id }
    val standing = (parked + tapped).mapNotNull { it.knownVehicle?.id }
    val underWay = others.filter { it.takenMillis != null }.maxByOrNull { it.takenMillis ?: 0 }?.takeIf { last ->
        (others + tapped).none { it.timeMillis >= (last.takenMillis ?: 0) } && last.knownVehicle?.id !in standing
    }
    val shown = parked + listOfNotNull(underWay)
    val known = vehicles.filter {
        it.isKnown && it.transport == tapped.transport && it.id !in standing && it.id != underWay?.knownVehicle?.id
    }
    return shown.map(SwapOption::Other) + known.map(SwapOption::Known) + SwapOption.New
}

/**
 * The [pins] that change, as they are after the user said that the [tapped] one is of [option]. The trip that wrongly took a pin gives
 * it back, marked so that the keeper leaves it there, and the pin that it did take goes. A pin that is the
 * right one is never closer to it than [reachMeters], or the trip would have taken that. All pins involved have a known
 * vehicle afterwards, or they couldn't be told apart: one made here at [nowMillis] has a negative id and is still to be stored.
 */
fun swapVehicle(pins: List<ParkPin>, tapped: ParkPin, option: SwapOption, reachMeters: Double, nowMillis: Long): List<ParkPin> {
    val swap = VehicleSwap(pins.filter { it.transport == tapped.transport }, reachMeters, nowMillis)
    val changed = when (option) {
        is SwapOption.Known -> swap.isOf(tapped, option.vehicle)
        SwapOption.New -> swap.isOf(tapped, swap.madeFor(tapped, MADE_FOR_DRIVEN))
        is SwapOption.Other -> when {
            option.isUnderWay -> swap.underWay(took = option.pin, right = tapped)
            option.pin.timeMillis > tapped.timeMillis -> swap.parked(option.pin, tapped)
            else -> swap.parked(tapped, option.pin)
        }
    }
    // Other pins that change can be of them too.
    val known = changed.mapNotNull { it.knownVehicle }.associateBy { it.id }
    return changed.map { pin -> pin.copy(vehicle = known[pin.vehicle?.id] ?: pin.vehicle) }
}

private const val MADE_FOR_DRIVEN = -1L
private const val MADE_FOR_LEFT = -2L

private class VehicleSwap(private val pins: List<ParkPin>, private val reachMeters: Double, private val nowMillis: Long) {
    private val chain = PinChain(pins, reachMeters)

    /** The moment differs with the [id] too: a restore knows a vehicle by it. */
    fun madeFor(pin: ParkPin, id: Long) = Vehicle(id, pin.transport, nowMillis - id)

    /** What [pin] is of, which is another than the app thought the [other] to be of. */
    private fun drivenOf(pin: ParkPin, other: ParkPin): Vehicle = pin.knownVehicle
        ?: pin.vehicle?.takeIf { it.id != other.vehicle?.id }?.copy(isKnown = true) ?: madeFor(pin, MADE_FOR_DRIVEN)

    /** [pin] is of [vehicle], which stands nowhere: that is as much as is known, so only the trip to this pin was another's. */
    fun isOf(pin: ParkPin, vehicle: Vehicle): List<ParkPin> =
        // When the trip took the pin of [vehicle] itself, nothing was wrong.
        relabelled(listOf(pin), vehicle, chain.tripsTo(pin).firstOrNull()?.takeIf { it.vehicle?.id != vehicle.id }, pin)

    /** The trip going on [took] a pin, but it was the [right] one it should have taken. */
    fun underWay(took: ParkPin, right: ParkPin): List<ParkPin> = listOf(
        giveBack(took, took),
        take(right, checkNotNull(took.takenMillis)).copy(vehicle = drivenOf(right, took)),
    )

    /** The trip to the [newer] pin was with what the [older] pin is of. */
    fun parked(newer: ParkPin, older: ParkPin): List<ParkPin> {
        val driven = drivenOf(older, newer)
        val before = chain.tripsTo(newer)
        // Where both stood side by side is where the wrong one was taken; all trips since were with the right one.
        val sideBySide = before.indexOfFirst { (it.takenMillis ?: 0) >= older.timeMillis && it.isWithin(reachMeters, older.standsAt) }
        // Or the user once said the trip that began this row didn't take the older pin, and now that it did.
        val keptMillis = older.keptMillis?.takeIf { sideBySide < 0 && chain.isFirstSince(it, before.lastOrNull() ?: newer) }
        val took = before.getOrNull(sideBySide) ?: before.firstOrNull().takeIf { keptMillis == null }
        val between = if (keptMillis != null) before else before.take(maxOf(sideBySide, 0))
        val isExchange = took == null && keptMillis == null && newer.knownVehicle != null
        val left = if (isExchange) {
            older.copy(vehicle = newer.vehicle)
        } else {
            take(older, took?.takenMillis ?: keptMillis ?: (newer.timeMillis - 1)).copy(vehicle = driven)
        }
        return relabelled(listOf(newer) + between, driven, took, newer) + left
    }

    /** The [arrived] pins are of [vehicle], and [took], if any, comes back as what [holder] was thought to be of. */
    private fun relabelled(arrived: List<ParkPin>, vehicle: Vehicle, took: ParkPin?, holder: ParkPin): List<ParkPin> {
        // What else the trips replaced where they arrived stays gone, though it was replaced as another vehicle's.
        val replaced = pins.filter { pin -> pin != took && pin !in arrived && arrived.any { it.replaced(pin) } }
        return arrived.map { it.copy(vehicle = vehicle) } + listOfNotNull(took?.let { giveBack(it, holder) }) +
            replaced.map { it.copy(removal = it.removal?.copy(by = PinRemoval.By.CORRECTION)) }
    }

    /** [pin] still stands there, with the vehicle that [holder] was thought to be of. */
    private fun giveBack(pin: ParkPin, holder: ParkPin): ParkPin =
        pin.copy(
            removal = null,
            vehicle = holder.knownVehicle ?: pin.knownVehicle ?: (holder.vehicle ?: pin.vehicle)?.copy(isKnown = true)
                ?: madeFor(pin, MADE_FOR_LEFT),
            keptMillis = pin.takenMillis?.takeIf { !chain.isReplaced(pin) },
            saidMillis = nowMillis,
        )

    /** A trip took [pin] at [atMillis], which is never before it was there. */
    private fun take(pin: ParkPin, atMillis: Long): ParkPin =
        pin.copy(removal = PinRemoval(maxOf(atMillis, pin.timeMillis + 1), PinRemoval.By.CORRECTION), keptMillis = null, saidMillis = null)
}

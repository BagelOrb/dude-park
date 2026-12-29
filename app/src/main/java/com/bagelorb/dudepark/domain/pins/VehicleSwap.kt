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

    /** One of the user's vehicles that is neither parked nor under way. */
    data class Own(val vehicle: Vehicle) : SwapOption

    /** Another one of the user's, which the app doesn't have yet. */
    data object New : SwapOption

    /** None of the user's: a bus, or somebody else's car. */
    data object NotMine : SwapOption
}

/**
 * What the [tapped] pin can be of instead: the user's own [vehicles] of its transport, those with one of the [pins] or under way first,
 * a new one, and none of the user's, unless it is a guess, which is that already. Nothing for a pin that is gone.
 */
fun swapOptions(pins: List<ParkPin>, vehicles: List<Vehicle>, tapped: ParkPin): List<SwapOption> {
    if (tapped.removal != null) return emptyList()
    val others = pins.filter { it.transport == tapped.transport && it.id != tapped.id }
    val parked = others.filter { it.removal == null && it.ownVehicle != null && it.ownVehicle?.id != tapped.ownVehicle?.id }
        .filter { pin -> pin == pin.vehicle?.let { lastPinOf(pins, it.id) } }.sortedByDescending { it.timeMillis }
    val standing = (parked + tapped).mapNotNull { it.ownVehicle?.id }
    val underWay = others.filter { it.takenMillis != null && it.ownVehicle != null }.maxByOrNull { it.takenMillis ?: 0 }?.takeIf { last ->
        (others + tapped).none { it.timeMillis >= (last.takenMillis ?: 0) } && last.ownVehicle?.id !in standing
    }
    val shown = parked + listOfNotNull(underWay)
    val elsewhere = vehicles.filter {
        it.isOwn && it.transport == tapped.transport && it.id !in standing && it.id != underWay?.ownVehicle?.id
    }
    return shown.map(SwapOption::Other) + elsewhere.map(SwapOption::Own) + SwapOption.New +
        listOfNotNull(SwapOption.NotMine.takeIf { tapped.ownVehicle != null })
}

/**
 * The [pins] that change, as they are after the user said that the [tapped] one is of [option]. The trip that wrongly took a pin gives
 * it back, marked so that the keeper leaves it there, and the pin that it did take goes. A pin that is the
 * right one is never closer to it than what a trip [reaches][ParkPinRules.reachMeters], or the trip would have taken that. All pins
 * involved are of an own vehicle afterwards, but for one that is [SwapOption.NotMine]: a vehicle made here at [nowMillis] has a negative
 * id and is still to be stored. A guess has no trip to correct: the user says where their vehicle stands.
 */
fun swapVehicle(pins: List<ParkPin>, tapped: ParkPin, option: SwapOption, rules: ParkPinRules, nowMillis: Long): List<ParkPin> =
    if (tapped.ownVehicle == null) claim(pins, tapped, option, rules, nowMillis) else swapOwn(pins, tapped, option, rules, nowMillis)

private fun claim(pins: List<ParkPin>, guess: ParkPin, option: SwapOption, rules: ParkPinRules, nowMillis: Long): List<ParkPin> {
    val vehicle = when (option) {
        is SwapOption.Own -> option.vehicle
        is SwapOption.Other -> option.pin.ownVehicle
        SwapOption.New, SwapOption.NotMine -> null
    }
    if (vehicle == null) {
        // Where it stood before goes with it: the app had thought that these were all of the same one.
        val made = guess.vehicle?.copy(isOwn = true) ?: Vehicle(MADE_FOR_DRIVEN, guess.transport, nowMillis)
        return listOf(guess.copy(vehicle = made, saidMillis = nowMillis))
    }
    val at = StandsAt(guess.timeMillis, guess.standsAt, guess, isFound = true)
    return placeVehicle(pins, vehicle, at, rules.nearMeters, nowMillis)
}

private fun swapOwn(pins: List<ParkPin>, tapped: ParkPin, option: SwapOption, rules: ParkPinRules, nowMillis: Long): List<ParkPin> {
    val reachMeters = rules.reachMeters
    val swap = VehicleSwap(pins.filter { it.transport == tapped.transport }, reachMeters, nowMillis)
    val changed = when (option) {
        is SwapOption.Own -> swap.isOf(tapped, option.vehicle)
        SwapOption.New -> swap.isOf(tapped, swap.madeFor(tapped, MADE_FOR_DRIVEN))
        SwapOption.NotMine -> swap.isOf(tapped.copy(isSet = false), swap.madeFor(tapped, MADE_FOR_DRIVEN).copy(isOwn = false))
        is SwapOption.Other -> when {
            option.isUnderWay -> swap.underWay(took = option.pin, right = tapped)
            option.pin.timeMillis > tapped.timeMillis -> swap.parked(option.pin, tapped)
            else -> swap.parked(tapped, option.pin)
        }
    }
    // Other pins that change can be of them too.
    val own = changed.mapNotNull { it.ownVehicle }.associateBy { it.id }
    val after = changed.map { pin -> pin.copy(vehicle = own[pin.vehicle?.id] ?: pin.vehicle) }
    val all = pins.filter { pin -> after.none { it.id == pin.id } } + after
    return after.map { pin ->
        val stands = pin.removal == null && pin.ownVehicle != null
        // Their word goes before where the vehicle was later than this pin.
        if (stands && lastPinOf(all, checkNotNull(pin.vehicle).id) != pin) pin.copy(saidMillis = nowMillis) else pin
    }
}

private const val MADE_FOR_DRIVEN = -1L
private const val MADE_FOR_LEFT = -2L

private class VehicleSwap(private val pins: List<ParkPin>, private val reachMeters: Double, private val nowMillis: Long) {
    private val chain = PinChain(pins, reachMeters)

    /** The moment differs with the [id] too: a restore knows a vehicle by it. */
    fun madeFor(pin: ParkPin, id: Long) = Vehicle(id, pin.transport, nowMillis - id)

    /** What [pin] is of, which is another than the app thought the [other] to be of. */
    private fun drivenOf(pin: ParkPin, other: ParkPin): Vehicle = pin.ownVehicle
        ?: pin.vehicle?.takeIf { it.id != other.vehicle?.id }?.copy(isOwn = true) ?: madeFor(pin, MADE_FOR_DRIVEN)

    /** [pin] is of [vehicle], which stands nowhere: that is as much as is known, so only the trip to this pin was another's. */
    fun isOf(pin: ParkPin, vehicle: Vehicle): List<ParkPin> {
        // When the trip took the pin of [vehicle] itself, nothing was wrong.
        val changed = relabelled(listOf(pin), vehicle, chain.tripsTo(pin).firstOrNull()?.takeIf { it.vehicle?.id != vehicle.id }, pin)
        // One from before its last place can have stayed behind.
        val stale = pins.filter { old -> old.vehicle?.id == vehicle.id && old.removal == null && changed.none { it.id == old.id } }
        return changed + stale.map { take(it, pin.timeMillis - 1) }
    }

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
        val isExchange = took == null && keptMillis == null && newer.ownVehicle != null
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
            vehicle = holder.ownVehicle ?: pin.ownVehicle ?: (holder.vehicle ?: pin.vehicle)?.copy(isOwn = true)
                ?: madeFor(pin, MADE_FOR_LEFT),
            keptMillis = pin.takenMillis?.takeIf { !chain.isReplaced(pin) },
            saidMillis = nowMillis,
        )

    /** A trip took [pin] at [atMillis], which is never before it was there. */
    private fun take(pin: ParkPin, atMillis: Long): ParkPin =
        pin.copy(removal = PinRemoval(maxOf(atMillis, pin.timeMillis + 1), PinRemoval.By.CORRECTION), keptMillis = null, saidMillis = null)
}

package com.bagelorb.dudepark.core.parkings

import com.bagelorb.dudepark.core.data.ParkPinRepository
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.SettingsAccess
import com.bagelorb.dudepark.core.settings.parkPinRulesOf
import com.bagelorb.dudepark.domain.parkings.CurrentParkings
import com.bagelorb.dudepark.domain.parkings.Parking
import com.bagelorb.dudepark.domain.parkings.ParkingSource
import com.bagelorb.dudepark.domain.parkings.isGuess
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.pins.metersBetween
import java.time.Clock
import java.time.Duration
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The one notification that says where something was parked. */
interface ParkingNotification {
    /** The id of the pin it is about; null while it isn't there, also when the user swiped it away. */
    val pinId: Long?

    /** Shows it, in place of what it said, with how far that is from [latest]; a [quiet] one makes no sound. */
    fun show(parking: Parking, latest: Loc?, quiet: Boolean)

    fun hide()
}

/**
 * Says where a vehicle was parked, as soon as the keeper of the pins has found that, in one [notification] that is about the newest
 * parking only (docs/specs/parking-notification.md). It is about a parking that Home shows, and follows what becomes of it. What it is
 * about is asked of the [notification] itself, so a restart needs no memory.
 */
class ParkingAnnouncer(
    private val parkings: ParkingFinder,
    private val pins: ParkPinRepository,
    private val latestLoc: Flow<Loc?>,
    private val settings: SettingsAccess,
    private val clock: Clock,
    private val notification: ParkingNotification,
    scope: CoroutineScope,
) {
    private val running = Mutex()

    /** What the notification says; null when that isn't known, as after a restart. */
    private var said: Parking? = null

    init {
        scope.launch {
            combine(parkings.current, settings.settings.map { it[SettingKeys.PINS_NOTIFY] }.distinctUntilChanged(), ::Pair)
                .collect { follow() }
        }
    }

    /**
     * The keeper has just added the pins with these [ids]. The newest is announced, if it is still there and its trip ended lately. A
     * guess is only while no vehicle is tracked: a bus leaves one too. It makes no sound, and neither does what replaces a parking of the
     * same trip, which was announced before, or a parking where the phone still is, as in a jam or on a ferry.
     */
    suspend fun announce(ids: Set<Long>) = running.withLock {
        if (!settings.settings.value[SettingKeys.PINS_NOTIFY]) return@withLock
        val current = parkings.current.first()
        val isTracking = (current.parked + current.left).any { it.vehicle?.isTracked == true }
        val new = (if (isTracking) current.parked else current.standing).filter { it.pinId in ids }.maxByOrNull { it.timeMillis }
        if (new != null && !isLate(new)) show(new, quiet = new.isGuess || isCorrection(new) || isStillAt(new))
    }

    /** The parkings have changed. Reads them anew, as [announce] can have come in between. */
    private suspend fun follow() = running.withLock {
        val pinId = notification.pinId ?: return@withLock
        val parking = parkings.current.first().standing.firstOrNull { it.pinId == pinId }
        if (parking == null || !settings.settings.value[SettingKeys.PINS_NOTIFY]) {
            notification.hide()
        } else if (parking != said) {
            show(parking, quiet = true)
        }
    }

    private suspend fun show(parking: Parking, quiet: Boolean) {
        notification.show(parking, latestLoc.first(), quiet)
        said = parking
    }

    /** Whether [parking] was found so late that it is no news, counted from when its trip could be known to have ended. */
    private fun isLate(parking: Parking): Boolean {
        val late = Duration.ofMinutes(settings.settings.value[SettingKeys.PINS_NOTIFY_LATE_MINUTES].toLong())
        return clock.millis() - parking.timeMillis > (minStop + late).toMillis()
    }

    private suspend fun isStillAt(parking: Parking): Boolean {
        val phone = latestLoc.first() ?: return false
        return metersBetween(parking.place, Place(phone.latitude, phone.longitude)) <= parkPinRulesOf(settings.settings.value).nearMeters
    }

    /** Whether the trip that ended at [parking] had another pin before, which the keeper took back. */
    private suspend fun isCorrection(parking: Parking): Boolean = pins.observeAll().first().any {
        it.id != parking.pinId && it.removal?.by == PinRemoval.By.TRIP && abs(it.timeMillis - parking.timeMillis) < minStop.toMillis()
    }

    private val minStop: Duration get() = parkPinRulesOf(settings.settings.value).minStop
}

private val Parking.pinId: Long? get() = (source as? ParkingSource.Pin)?.id

/** What Home shows as being parked now, guesses too. */
private val CurrentParkings.standing: List<Parking> get() = (parked + guesses).filter { it.leftMillis == null }

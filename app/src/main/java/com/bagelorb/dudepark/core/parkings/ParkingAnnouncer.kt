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
import kotlinx.coroutines.CancellationException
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
    /** What it is about; null while it isn't there, also when the user swiped it away. */
    val announced: Announced?

    /**
     * Shows it, in place of what it said, with how far that is from [latest]; a [quiet] one makes no sound. It keeps whether the parking
     * [has been heard][isHeard], also when the process ends.
     */
    fun show(parking: Parking, latest: Loc?, quiet: Boolean, isHeard: Boolean)

    fun hide()
}

/** The parking with [pinId] was announced, and [with a sound][isHeard] or without. */
data class Announced(val pinId: Long, val isHeard: Boolean)

/**
 * Says where a vehicle was parked, as soon as the keeper of the pins has found that, in one [notification] that is about the newest
 * parking only (docs/specs/parking-notification.md). It is about a parking that Home shows, and follows what becomes of it. What it is
 * about, and whether that was heard, is kept in the [notification] itself, so a restart needs no memory.
 */
class ParkingAnnouncer(
    private val parkings: ParkingFinder,
    private val pins: ParkPinRepository,
    private val latestLoc: Flow<Loc?>,
    private val settings: SettingsAccess,
    private val clock: Clock,
    private val notification: ParkingNotification,
    scope: CoroutineScope,
    private val log: (message: String, error: Throwable) -> Unit,
) {
    private val running = Mutex()

    /** What the notification says; null when that isn't known, as after a restart, and once it was hidden here. */
    private var said: Parking? = null

    /**
     * What the notification was last about, which counts on when it is gone: swiped away, or hidden as its pin was taken back. Null when
     * this process has neither shown nor hidden it. Only then the [notification] is asked, as Android can still report the one before for
     * a moment after a change.
     */
    private var last: Announced? = null

    init {
        scope.launch {
            combine(parkings.current, settings.settings.map { it[SettingKeys.PINS_NOTIFY] }.distinctUntilChanged(), ::Pair)
                .collect {
                    runCatching { follow() }.onFailure { error ->
                        if (error !is Exception || error is CancellationException) throw error
                        log("Following the parking failed", error)
                    }
                }
        }
    }

    /**
     * The keeper has just added the pins with these [ids]. The newest is announced, if it is still there, its trip ended lately and
     * the notification isn't about a newer one. A guess is only while Home has no tracked vehicle to show: a bus leaves one too. It makes
     * no sound, and neither does what replaces a parking of the same trip that was heard, or a parking where the phone still is, as in a
     * jam or on a ferry.
     */
    suspend fun announce(ids: Set<Long>) = running.withLock {
        if (!settings.settings.value[SettingKeys.PINS_NOTIFY]) return@withLock
        val current = parkings.current.first()
        val isTracking = (current.parked + current.left).any { it.vehicle?.isTracked == true }
        val new = (if (isTracking) current.parked else current.standing).filter { it.pinId in ids }.maxByOrNull { it.timeMillis }
        if (new == null || isLate(new)) return@withLock
        val last = last ?: notification.announced
        val shown = last?.let { current.standing.firstOrNull { it.pinId == last.pinId } }
        if (shown != null && shown.timeMillis > new.timeMillis) return@withLock
        val wasHeard = last?.isHeard == true && (shown?.pinId == new.pinId || isCorrection(new, last?.pinId))
        val quiet = wasHeard || new.isGuess || isStillAt(new)
        show(new, quiet, isHeard = wasHeard || !quiet)
    }

    /** The parkings have changed. Reads them anew, as [announce] can have come in between. */
    private suspend fun follow() = running.withLock {
        val isHidden = last != null && said == null
        val reported = notification.announced
        val about = last ?: reported
        if (isHidden || about == null) return@withLock
        val parking = parkings.current.first().standing.firstOrNull { it.pinId == about.pinId }
        if (parking == null || !settings.settings.value[SettingKeys.PINS_NOTIFY]) {
            notification.hide()
            said = null
            last = about
        } else if (parking != said && reported != null) {
            show(parking, quiet = true, about.isHeard)
        }
    }

    private suspend fun show(parking: Parking, quiet: Boolean, isHeard: Boolean) {
        notification.show(parking, latestLoc.first(), quiet, isHeard)
        said = parking
        last = parking.pinId?.let { Announced(it, isHeard) }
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

    /** Whether the pin with [pinId] was of the trip that ended at [parking], and the keeper took it back. */
    private suspend fun isCorrection(parking: Parking, pinId: Long?): Boolean = pins.observeAll().first().any {
        it.id == pinId && it.removal?.by == PinRemoval.By.TRIP && abs(it.timeMillis - parking.timeMillis) < minStop.toMillis()
    }

    private val minStop: Duration get() = parkPinRulesOf(settings.settings.value).minStop
}

private val Parking.pinId: Long? get() = (source as? ParkingSource.Pin)?.id

/** What Home shows as being parked now, guesses too. */
private val CurrentParkings.standing: List<Parking> get() = (parked + guesses).filter { it.leftMillis == null }

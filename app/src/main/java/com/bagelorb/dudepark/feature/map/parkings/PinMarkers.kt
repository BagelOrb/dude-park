package com.bagelorb.dudepark.feature.map.parkings

import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.ui.PinColor
import com.bagelorb.dudepark.core.ui.PinIcon
import com.bagelorb.dudepark.core.ui.PinLook
import com.bagelorb.dudepark.domain.parkings.Parking
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.feature.map.CameraTarget
import com.bagelorb.dudepark.feature.map.GeoPoint
import com.bagelorb.dudepark.feature.map.cameraFor

/** One parking on the map. */
sealed interface PinMarker {
    val position: GeoPoint

    /** The radius of the circle around it; null for none, while the accuracy ring is there instead. */
    val accuracyMeters: Float?

    /** An answer, in the look of what is parked; [isFaded] when it has left. A guess looks like one. */
    data class Pin(
        override val position: GeoPoint,
        override val accuracyMeters: Float?,
        val look: PinLook,
        val isFaded: Boolean = false,
    ) : PinMarker

    /** A detected place, with its [number] in the list. */
    data class Numbered(override val position: GeoPoint, override val accuracyMeters: Float?, val number: Int) : PinMarker
}

/** One of several trips on the map, in the [color] of its vehicle. A [way] of one place is where the phone stood still. */
data class TripLine(val way: List<GeoPoint>, val color: Int, val emphasis: Emphasis) {
    enum class Emphasis { NORMAL, FADED, SELECTED }
}

internal fun Place.toGeoPoint() = GeoPoint(latitude, longitude)

internal fun GeoPoint.toPlace() = Place(latitude, longitude)

/** A parking mark doesn't tell what is parked there, so it has a look of its own. */
private val MARK_LOOK = PinLook(PinIcon.PARKING, PinColor.PURPLE)

internal fun Parking.look(looks: Map<Transport, PinLook>): PinLook = transport?.let(looks::get)?.of(vehicle) ?: MARK_LOOK

/** The pin of [parking]; while that [is moved][isMoving] it is faded, as the pin in the middle of the map is where it will be. */
internal fun pinOf(parking: Parking, looks: Map<Transport, PinLook>, accuracyMeters: Float?, isMoving: Boolean = false): PinMarker.Pin {
    val isFaded = isMoving || parking.leftMillis != null
    return PinMarker.Pin(parking.place.toGeoPoint(), accuracyMeters.takeUnless { isMoving }, parking.look(looks), isFaded)
}

/**
 * What the home map draws: the numbered detected places below, so that the answers are never covered. A guess that is among them only has
 * its number. While the location of the shown parking is changed it has no circle: the ring tells how accurate it becomes.
 */
internal fun markersOf(state: HomeUiState): List<PinMarker> {
    val others = state.others.orEmpty()
    val answers = state.current?.parkings.orEmpty().filter { answer -> others.none { it.source == answer.source } }
    return numbered(others, state.ring) + answers.map { answer ->
        val isChanged = state.mode == HomeMode.CHANGE_LOCATION && answer.source == state.shown?.source
        pinOf(answer, state.looks, state.ring.accuracyOf(answer), isChanged)
    }
}

/**
 * What the map of one parking draws: the other vehicles, and the parking itself last. That has no circle while it [is moved][isMoving], as
 * the ring tells how accurate it becomes.
 */
internal fun markersOf(state: ParkingUiState, isMoving: Boolean): List<PinMarker> =
    state.others.map { pinOf(it, state.looks, state.ring.accuracyOf(it)) } +
        listOfNotNull(state.parking).map { pinOf(it, state.looks, state.ring.accuracyOf(it), isMoving) }

/** The detected [places], with the numbers they have in the list and their accuracy by [rules]. */
internal fun numbered(places: List<Parking>, rules: RingRules): List<PinMarker.Numbered> =
    places.mapIndexed { index, parking -> PinMarker.Numbered(parking.place.toGeoPoint(), rules.accuracyOf(parking), index + 1) }

/**
 * What the home map looks at: the shown parking, with the whole [way] of its trip in its details or while it [isUnderWay], or [me] when
 * there is no parking at all.
 * *Change location* has the camera of its [LocationChooser].
 */
internal fun cameraOf(state: HomeUiState, me: GeoPoint?, way: List<GeoPoint> = emptyList(), isUnderWay: Boolean = false): CameraTarget? {
    if (state.current == null) return null
    val parking = state.shown?.place?.toGeoPoint()
    if (parking != null && (isUnderWay || state.mode == HomeMode.DETAILS)) return cameraFor(way + parking)
    return cameraFor(listOfNotNull(parking ?: me))
}

/**
 * What the home map looks at instead of [cameraOf] while it has no streets: the answer together with [me], as a pin alone tells nothing
 * then. Null for the same, as where a trip is shown.
 */
internal fun cameraWithoutStreetsOf(state: HomeUiState, me: GeoPoint?, isUnderWay: Boolean): CameraTarget? {
    if (isUnderWay || state.mode != HomeMode.ANSWER) return null
    val parking = state.shown?.place?.toGeoPoint() ?: return null
    return me?.let { cameraFor(listOf(parking, it)) }
}

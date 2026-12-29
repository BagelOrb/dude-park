package com.bagelorb.dudepark.feature.map.spots

import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.ui.PinColor
import com.bagelorb.dudepark.core.ui.PinIcon
import com.bagelorb.dudepark.core.ui.PinLook
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.spots.ParkingSpot
import com.bagelorb.dudepark.feature.map.CameraTarget
import com.bagelorb.dudepark.feature.map.GeoPoint
import com.bagelorb.dudepark.feature.map.cameraFor

/** One parking spot on the map. */
sealed interface SpotMarker {
    val position: GeoPoint

    /** An answer, in the look of what is parked; [isFaded] when it has left. A guess looks like one. */
    data class Pin(override val position: GeoPoint, val look: PinLook, val isFaded: Boolean = false) : SpotMarker

    /** Another possibility, with its [number] in the list. */
    data class Numbered(override val position: GeoPoint, val number: Int) : SpotMarker
}

internal fun Place.toGeoPoint() = GeoPoint(latitude, longitude)

/** A parking mark doesn't tell what is parked there, so it has a look of its own. */
private val MARK_LOOK = PinLook(PinIcon.PARKING, PinColor.PURPLE)

internal fun ParkingSpot.look(looks: Map<Transport, PinLook>): PinLook = transport?.let(looks::get)?.of(vehicle) ?: MARK_LOOK

internal fun HomeAnswer.look(looks: Map<Transport, PinLook>): PinLook = when (this) {
    is HomeAnswer.At -> spot.look(looks)
    is HomeAnswer.NoPlace -> looks.getValue(vehicle.transport).of(vehicle)
}

internal fun pinOf(spot: ParkingSpot, looks: Map<Transport, PinLook>) =
    SpotMarker.Pin(spot.place.toGeoPoint(), spot.look(looks), isFaded = spot.leftMillis != null)

/**
 * What the home map draws: the numbered others below, so that the answers are never covered. A guess that is among the others only has its
 * number.
 */
internal fun markersOf(state: HomeUiState): List<SpotMarker> {
    val others = state.others.orEmpty()
    val answers = state.current?.spots.orEmpty().filter { answer -> others.none { it.source == answer.source } }
    return others.mapIndexed { index, spot -> SpotMarker.Numbered(spot.place.toGeoPoint(), index + 1) } +
        answers.map { pinOf(it, state.looks) }
}

/**
 * What the home map looks at: the shown spot, with the whole [way] of its last trip in its details; all possibilities while they are
 * listed; or [me] when there is no spot at all. A pin that is being moved starts in the middle, or where it was [before] the screen was
 * made anew.
 */
internal fun cameraOf(state: HomeUiState, me: GeoPoint?, way: List<GeoPoint> = emptyList(), before: GeoPoint? = null): CameraTarget? {
    if (state.current == null) return null
    val spot = state.shownSpot?.place?.toGeoPoint()
    if (spot != null && state.mode == HomeMode.MOVING) return CameraTarget.Single(before ?: spot)
    if (spot != null && state.mode == HomeMode.DETAILS) return cameraFor(way + spot)
    return cameraFor((listOfNotNull(spot) + state.others.orEmpty().map { it.place.toGeoPoint() }).ifEmpty { listOfNotNull(me) })
}

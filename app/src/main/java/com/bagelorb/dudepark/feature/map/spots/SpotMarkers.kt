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

    /** A detected place, with its [number] in the list. */
    data class Numbered(override val position: GeoPoint, val number: Int) : SpotMarker
}

internal fun Place.toGeoPoint() = GeoPoint(latitude, longitude)

internal fun GeoPoint.toPlace() = Place(latitude, longitude)

/** A parking mark doesn't tell what is parked there, so it has a look of its own. */
private val MARK_LOOK = PinLook(PinIcon.PARKING, PinColor.PURPLE)

internal fun ParkingSpot.look(looks: Map<Transport, PinLook>): PinLook = transport?.let(looks::get)?.of(vehicle) ?: MARK_LOOK

internal fun pinOf(spot: ParkingSpot, looks: Map<Transport, PinLook>) =
    SpotMarker.Pin(spot.place.toGeoPoint(), spot.look(looks), isFaded = spot.leftMillis != null)

/**
 * What the home map draws: the numbered detected places below, so that the answers are never covered. A guess that is among them only has
 * its number.
 */
internal fun markersOf(state: HomeUiState): List<SpotMarker> {
    val others = state.others.orEmpty()
    val answers = state.current?.spots.orEmpty().filter { answer -> others.none { it.source == answer.source } }
    return numbered(others) + answers.map { pinOf(it, state.looks) }
}

/** What the map of one spot draws: the other vehicles, and the spot itself last. */
internal fun markersOf(state: SpotUiState): List<SpotMarker> = (state.others + listOfNotNull(state.spot)).map { pinOf(it, state.looks) }

/** The detected [places], with the numbers they have in the list. */
internal fun numbered(places: List<ParkingSpot>): List<SpotMarker.Numbered> =
    places.mapIndexed { index, spot -> SpotMarker.Numbered(spot.place.toGeoPoint(), index + 1) }

/**
 * What the home map looks at: the shown spot, with the whole [way] of its trip in its details or while it [isUnderWay], or [me] when
 * there is no spot at all.
 * *Change location* has the camera of its [LocationChooser].
 */
internal fun cameraOf(state: HomeUiState, me: GeoPoint?, way: List<GeoPoint> = emptyList(), isUnderWay: Boolean = false): CameraTarget? {
    if (state.current == null) return null
    val spot = state.shown?.place?.toGeoPoint()
    if (spot != null && (isUnderWay || state.mode == HomeMode.DETAILS)) return cameraFor(way + spot)
    return cameraFor(listOfNotNull(spot ?: me))
}

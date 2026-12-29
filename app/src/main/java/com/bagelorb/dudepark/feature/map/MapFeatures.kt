package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.track.AnalysedPoint
import com.bagelorb.dudepark.core.track.AnalysedTrack
import com.bagelorb.dudepark.domain.detection.TrackMove
import com.bagelorb.dudepark.domain.detection.TrackPoint
import java.time.Instant
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

data class GeoPoint(val latitude: Double, val longitude: Double)

/** What a stationary point adds to the tap card: when the period ended, how many locs it merges and how many of those are outliers. */
data class StationaryPeriod(val endTime: Instant, val locCount: Int, val outlierCount: Int = 0)

/** One dot on the map: a loc's or a stationary period's position with what the tap card shows. */
data class MapPoint(
    val position: GeoPoint,
    /** The loc's time, or the start of the stationary period. */
    val time: Instant,
    val accuracyMeters: Float?,
    /** The activity estimate that belongs to [time], if any. */
    val activity: ActivityEstimate? = null,
    /** Set for a stationary point, null for a single loc. */
    val period: StationaryPeriod? = null,
    /** The colouring class: that of the point's activity period. */
    val activityClass: ActivityClass,
    /** The Move segment the loc belongs to; null for a stationary point and for a loc of no Move. */
    val move: TrackMove? = null,
    /** Whether the piece to the next point is untracked: no line leads on from here. */
    val untrackedAfter: Boolean = false,
)

/**
 * The piece of track between two successive map points, drawn in the colour of [activityClass], and not at all when it is untracked
 * (null); [move] is set when it lies within a Move.
 */
data class LinePiece(val from: GeoPoint, val to: GeoPoint, val activityClass: ActivityClass?, val move: TrackMove? = null)

/** Where the camera should look once the map has data. */
sealed interface CameraTarget {
    /** Nothing to show: use the map's default view. */
    data object Default : CameraTarget

    /** All locs are at one place: centre on it at a street-level zoom, or further out so that at least [minMeters] is in view. */
    data class Single(val point: GeoPoint, val minMeters: Double = 0.0) : CameraTarget

    /** Fit the bounding box of all locs. */
    data class Fit(val south: Double, val west: Double, val north: Double, val east: Double) : CameraTarget
}

/** Everything the map draws, in plain Kotlin types (converted to MapLibre types in `MapLibreAdapter`). */
data class MapFeatures(
    /** One per track point, oldest first. */
    val points: List<MapPoint>,
    /**
     * The track through all points in time order, one piece between each two successive points (points − 1 pieces); empty with fewer than
     * two points.
     */
    val line: List<LinePiece>,
    /** One closed accuracy ring per loc with a known, positive accuracy, oldest first. */
    val circles: List<List<GeoPoint>> = emptyList(),
    val camera: CameraTarget,
)

/** Turns the analysed track into what the map draws and where to look: only geometry, the classes are the analysis's. */
fun buildMapFeatures(track: AnalysedTrack, checkCancelled: () -> Unit = {}): MapFeatures {
    val points = track.points.mapIndexed { i, point ->
        checkCancelled()
        point.toMapPoint(untrackedAfter = i < track.pieces.size && track.pieces[i].activityClass == null)
    }
    return MapFeatures(
        points = points,
        line = track.pieces.mapIndexed { i, piece ->
            LinePiece(points[i].position, points[i + 1].position, piece.activityClass, piece.move)
        },
        circles = points.mapNotNull { p ->
            p.accuracyMeters?.takeIf { it > 0f }?.let { accuracyCircle(p.position, it.toDouble()) }
        },
        camera = cameraFor(points.map { it.position }),
    )
}

private fun AnalysedPoint.toMapPoint(untrackedAfter: Boolean): MapPoint = when (point) {
    is TrackPoint.Single -> MapPoint(
        GeoPoint(point.loc.latitude, point.loc.longitude), point.loc.time, point.loc.accuracyMeters, estimate,
        activityClass = activityClass, move = point.move, untrackedAfter = untrackedAfter,
    )
    is TrackPoint.Stationary -> MapPoint(
        GeoPoint(point.latitude, point.longitude), point.time, point.accuracyMeters, estimate,
        StationaryPeriod(point.endTime, point.locCount, point.outlierCount), activityClass = activityClass, untrackedAfter = untrackedAfter,
    )
}

internal fun cameraFor(positions: List<GeoPoint>): CameraTarget {
    if (positions.isEmpty()) return CameraTarget.Default
    val south = positions.minOf { it.latitude }
    val north = positions.maxOf { it.latitude }
    val west = positions.minOf { it.longitude }
    val east = positions.maxOf { it.longitude }
    // Locs closer than this (about 100 m) would make a fit zoom to the maximum: look at their middle instead.
    return if (north - south < MIN_FIT_SPAN_DEGREES && east - west < MIN_FIT_SPAN_DEGREES) {
        CameraTarget.Single(GeoPoint((south + north) / 2, (west + east) / 2))
    } else {
        CameraTarget.Fit(south, west, north, east)
    }
}

private const val MIN_FIT_SPAN_DEGREES = 0.001

/**
 * A closed geodesic ring of [radiusMeters] around [center] (the first point equals the last, [points] + 1 in all),
 * built with the spherical destination-point formula, so it stays circular on the ground at any latitude.
 */
fun accuracyCircle(center: GeoPoint, radiusMeters: Double, points: Int = 64): List<GeoPoint> {
    val lat = Math.toRadians(center.latitude)
    val lon = Math.toRadians(center.longitude)
    val angular = radiusMeters / EARTH_RADIUS_METERS
    val ring = (0 until points).map { i ->
        val bearing = 2 * Math.PI * i / points
        val destLat = asin(sin(lat) * cos(angular) + cos(lat) * sin(angular) * cos(bearing))
        val destLon = lon + atan2(sin(bearing) * sin(angular) * cos(lat), cos(angular) - sin(lat) * sin(destLat))
        GeoPoint(Math.toDegrees(destLat), Math.toDegrees(destLon))
    }
    return ring + ring.first()
}

private const val EARTH_RADIUS_METERS = 6_371_008.8

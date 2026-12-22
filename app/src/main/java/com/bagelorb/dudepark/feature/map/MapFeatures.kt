package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.estimateFor
import com.bagelorb.dudepark.core.ui.ActivityClass
import com.bagelorb.dudepark.core.ui.activityClass
import com.bagelorb.dudepark.core.ui.intervalClass
import com.bagelorb.dudepark.domain.detection.TrackPoint
import java.time.Duration
import java.time.Instant
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

data class GeoPoint(val latitude: Double, val longitude: Double)

/** What a stationary point adds to the tap card: when the period ended, how many fixes it merges and how many of those are outliers. */
data class StationaryPeriod(val endTime: Instant, val fixCount: Int, val outlierCount: Int = 0)

/** One dot on the map: a fix's or a stationary period's position with what the tap card shows. */
data class FixPoint(
    val position: GeoPoint,
    /** The fix's time, or the start of the stationary period. */
    val time: Instant,
    val accuracyMeters: Float?,
    /** The activity estimate that belongs to [time], if any. */
    val activity: ActivityEstimate? = null,
    /** Set for a stationary point, null for a single fix. */
    val period: StationaryPeriod? = null,
    /** The colouring class: [intervalClass] over the period for a stationary point, else the class of [activity]; Unknown without one. */
    val activityClass: ActivityClass = activity?.activityClass() ?: ActivityClass.UNKNOWN,
)

/** The piece of track between two successive map points, drawn in the colour of [activityClass]. */
data class LinePiece(val from: GeoPoint, val to: GeoPoint, val activityClass: ActivityClass)

/** Where the camera should look once the map has data. */
sealed interface CameraTarget {
    /** Nothing to show: use the map's default view. */
    data object Default : CameraTarget

    /** All fixes are at one place: centre on it at a street-level zoom. */
    data class Single(val point: GeoPoint) : CameraTarget

    /** Fit the bounding box of all fixes. */
    data class Fit(val south: Double, val west: Double, val north: Double, val east: Double) : CameraTarget
}

/** Everything the map draws, in plain Kotlin types (converted to MapLibre types in `MapLibreAdapter`). */
data class MapFeatures(
    /** One per track point, oldest first. */
    val points: List<FixPoint>,
    /** The track through all points in time order, one piece between each two successive points (points − 1 pieces); empty with fewer than two points. */
    val line: List<LinePiece>,
    /** One closed accuracy ring per fix with a known, positive accuracy, oldest first. */
    val circles: List<List<GeoPoint>> = emptyList(),
    val camera: CameraTarget,
)

/** Turns the track points (and the estimates that belong to their start times) into what the map draws and where to look. Sorts by time, so input order doesn't matter. */
fun buildMapFeatures(
    trackPoints: List<TrackPoint>,
    estimates: List<ActivityEstimate> = emptyList(),
    estimateMaxAge: Duration,
    maxGap: Duration,
    checkCancelled: () -> Unit = {},
): MapFeatures {
    val points = trackPoints.sortedBy { it.time }.map {
        checkCancelled()
        it.toFixPoint(estimates, estimateMaxAge)
    }
    val positions = points.map { it.position }
    return MapFeatures(
        points = points,
        line = linePieces(points, estimates, estimateMaxAge, maxGap),
        circles = points.mapNotNull { p ->
            p.accuracyMeters?.takeIf { it > 0f }?.let { accuracyCircle(p.position, it.toDouble()) }
        },
        camera = cameraFor(positions),
    )
}

private fun TrackPoint.toFixPoint(estimates: List<ActivityEstimate>, maxAge: Duration): FixPoint = when (this) {
    is TrackPoint.Single ->
        FixPoint(GeoPoint(fix.latitude, fix.longitude), fix.time, fix.accuracyMeters, estimateFor(fix.time, estimates, maxAge))
    is TrackPoint.Stationary ->
        FixPoint(
            GeoPoint(latitude, longitude), time, accuracyMeters, estimateFor(time, estimates, maxAge), StationaryPeriod(endTime, fixCount, outlierCount),
            activityClass = intervalClass(time, endTime, estimates, maxAge, exclude = REGION_EXCLUDE),
        )
}

/** The end of the period a point stands for: a stationary point's end, a fix's own time. */
private val FixPoint.endTime: Instant get() = period?.endTime ?: time

/**
 * One piece between each two successive [points], coloured by the interval from the first point's end to the second's start (one
 * rule for every region: [intervalClass] without Unknown). An empty interval takes the estimate matched to the second point, and a
 * piece across more than [maxGap] is Unknown: a gap in the recording makes no claim.
 */
private fun linePieces(points: List<FixPoint>, estimates: List<ActivityEstimate>, maxAge: Duration, maxGap: Duration): List<LinePiece> =
    points.zipWithNext { a, b ->
        val activityClass = when {
            Duration.between(a.endTime, b.time) > maxGap -> ActivityClass.UNKNOWN
            b.time <= a.endTime -> estimateFor(b.time, estimates, maxAge)?.activityClass() ?: ActivityClass.UNKNOWN
            else -> intervalClass(a.endTime, b.time, estimates, maxAge, exclude = REGION_EXCLUDE)
        }
        LinePiece(a.position, b.position, activityClass)
    }

/** Unknown is never a vote in a region of the map: a region is the label that occurs most among the others. */
private val REGION_EXCLUDE = setOf(ActivityClass.UNKNOWN)

internal fun cameraFor(positions: List<GeoPoint>): CameraTarget {
    if (positions.isEmpty()) return CameraTarget.Default
    val south = positions.minOf { it.latitude }
    val north = positions.maxOf { it.latitude }
    val west = positions.minOf { it.longitude }
    val east = positions.maxOf { it.longitude }
    // Fixes closer than this (about 100 m) would make a fit zoom to the maximum: look at their middle instead.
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

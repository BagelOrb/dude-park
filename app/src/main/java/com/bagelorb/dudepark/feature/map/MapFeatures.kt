package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.LocationFix
import com.bagelorb.dudepark.core.model.estimateFor
import java.time.Instant

data class GeoPoint(val latitude: Double, val longitude: Double)

/** One dot on the map: a fix's position with what the tap card shows. */
data class FixPoint(
    val position: GeoPoint,
    val time: Instant,
    val accuracyMeters: Float?,
    /** The activity estimate that belongs to this fix, if any. */
    val activity: ActivityEstimate? = null,
)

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
    /** One per fix, oldest first. */
    val points: List<FixPoint>,
    /** The track through all points in time order; empty with fewer than two fixes. */
    val line: List<GeoPoint>,
    val camera: CameraTarget,
)

/** Turns the location log (and the estimates that belong to its fixes) into what the map draws and where to look. Sorts by time, so input order doesn't matter. */
fun buildMapFeatures(fixes: List<LocationFix>, estimates: List<ActivityEstimate> = emptyList()): MapFeatures {
    val points = fixes.sortedBy { it.time }.map {
        FixPoint(GeoPoint(it.latitude, it.longitude), it.time, it.accuracyMeters, estimateFor(it.time, estimates))
    }
    val positions = points.map { it.position }
    return MapFeatures(
        points = points,
        line = if (positions.size >= 2) positions else emptyList(),
        camera = cameraFor(positions),
    )
}

private fun cameraFor(positions: List<GeoPoint>): CameraTarget {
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

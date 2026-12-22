package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.model.LocationFix
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The standard deviation per axis (metres) of a fix with the given accuracy. Android's accuracy is the radius of 68 % confidence;
 * with a 2-D isotropic normal error the distance to the true position is Rayleigh distributed, P(r <= a) = 1 - exp(-a^2 / 2 sigma^2) = 0.68.
 */
fun sigmaFromAccuracy(accuracyMeters: Double): Double = accuracyMeters / RADIUS_PER_SIGMA

/** The 68 % radius (metres) of a position with standard deviation [sigmaMeters] per axis; the inverse of [sigmaFromAccuracy]. */
fun accuracyFromSigma(sigmaMeters: Double): Double = sigmaMeters * RADIUS_PER_SIGMA

/** The distance in metres between two positions (haversine). */
fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2) * sin(dLat / 2) +
        cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
    return 2 * EARTH_RADIUS_METERS * asin(sqrt(a))
}

/** The value c with P(chi-square with 2 degrees of freedom > c) = [alpha], that is c = -2 ln(alpha). */
fun chiSquare2Critical(alpha: Double): Double = -2 * ln(alpha)

/**
 * Drops fixes without accuracy, with accuracy of 0 or below, or worse than [limit] metres (the limit itself is kept). A null
 * [limit] keeps them all.
 */
fun filterInaccurate(fixes: List<LocationFix>, limit: Float?): List<LocationFix> =
    if (limit == null) fixes else fixes.filter { fix -> fix.accuracyMeters?.let { it > 0f && it <= limit } == true }

/** √(2 ln(1 / (1 − 0.68))), rounded as in the specs and in `scripts/segmentation/seg.py`. */
private const val RADIUS_PER_SIGMA = 1.510
internal const val EARTH_RADIUS_METERS = 6_371_008.8

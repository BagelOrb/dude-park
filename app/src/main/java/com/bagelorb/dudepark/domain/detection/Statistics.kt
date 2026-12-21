package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.model.LocationFix
import kotlin.math.ln
import kotlin.math.sqrt

/** The significance level α used by every statistical test of the stationary merge: a 5 % chance of calling noise a real difference. */
const val DEFAULT_SIGNIFICANCE = 0.05

/** Fixes with a worse accuracy (metres) are hidden by [filterInaccurate] by default. */
const val DEFAULT_ACCURACY_LIMIT = 50f

/**
 * The standard deviation per axis (metres) of a fix with the given accuracy. Android's accuracy is the radius of 68 % confidence;
 * with a 2-D isotropic normal error the distance to the true position is Rayleigh distributed, P(r <= a) = 1 - exp(-a^2 / 2 sigma^2) = 0.68.
 */
fun sigmaFromAccuracy(accuracyMeters: Double): Double = accuracyMeters / sqrt(2 * ln(1 / (1 - CONFIDENCE_OF_ACCURACY)))

/** The value c with P(chi-square with 2 degrees of freedom > c) = [alpha], that is c = -2 ln(alpha). */
fun chiSquare2Critical(alpha: Double): Double = -2 * ln(alpha)

/** Drops fixes without accuracy, with accuracy of 0 or below, or worse than [limit] metres (the limit itself is kept). */
fun filterInaccurate(fixes: List<LocationFix>, limit: Float): List<LocationFix> =
    fixes.filter { fix -> fix.accuracyMeters?.let { it > 0f && it <= limit } == true }

private const val CONFIDENCE_OF_ACCURACY = 0.68

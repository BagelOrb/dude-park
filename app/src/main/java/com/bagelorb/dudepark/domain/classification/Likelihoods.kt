package com.bagelorb.dudepark.domain.classification

import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.domain.detection.activityClass
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.ln1p
import kotlin.math.sqrt

/**
 * ln L_k(v) for every class of a [speed] with error [speedSigma] (m/s): a mix of standing still (half-normal), moving at the class's
 * speed (normal) and, for a share of nonsense speeds, anything. In logs throughout, so that no setting gives a log of 0.
 */
internal fun logSpeedLikelihoods(speed: Double, speedSigma: Double, settings: ClassificationSettings): DoubleArray {
    val standing = ln(2.0) + logNormalDensity(speed, spread(settings.stillSpeedSpreadMetersPerSecond, speedSigma))
    val logNonsense = ln(settings.outlierFraction) - ln(settings.maxSpeedMetersPerSecond)
    val logSense = ln1p(-settings.outlierFraction)

    fun withNonsense(logDensity: Double) = logSum(logSense + logDensity, logNonsense)

    fun moving(type: ClassSpeed): Double {
        val normal = logNormalDensity(speed - type.meanMetersPerSecond, spread(type.spreadMetersPerSecond, speedSigma))
        return withNonsense(logSum(ln(type.standstillFraction) + standing, ln1p(-type.standstillFraction) + normal))
    }

    // In the order of CLASSES.
    return doubleArrayOf(withNonsense(standing), moving(settings.onFoot), moving(settings.bicycle), moving(settings.vehicle))
}

/**
 * ln((c_k + f) / (1 + 4f)) for every class, where c_k is the class's share of the confidences for the four classes and f the [floor];
 * null when the estimate says nothing about them (only Tilting and Unknown).
 */
internal fun logEstimateLikelihoods(estimate: ActivityEstimate, floor: Double): DoubleArray? {
    val sums = DoubleArray(CLASSES.size)
    for ((type, confidence) in estimate.confidences) {
        val index = CLASSES.indexOf(type.activityClass())
        if (index >= 0) sums[index] += confidence.toDouble()
    }
    val total = sums.sum()
    if (total <= 0) return null
    return DoubleArray(CLASSES.size) { ln((sums[it] / total + floor) / (1 + CLASSES.size * floor)) }
}

private fun spread(a: Double, b: Double): Double = sqrt(a * a + b * b)

private fun logNormalDensity(offset: Double, sigma: Double): Double = -0.5 * (offset / sigma) * (offset / sigma) - ln(sigma * sqrt(2 * PI))

/** ln(e^a + e^b), where either may be minus infinity. */
private fun logSum(a: Double, b: Double): Double {
    val high = maxOf(a, b)
    return if (high == Double.NEGATIVE_INFINITY) high else high + ln1p(exp(minOf(a, b) - high))
}

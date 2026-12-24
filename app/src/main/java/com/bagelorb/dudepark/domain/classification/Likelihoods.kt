package com.bagelorb.dudepark.domain.classification

import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.domain.detection.confidencePerClass
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.ln1p
import kotlin.math.sqrt

/**
 * ln L_k(v) for every class of a [speed] with error [speedSigma] (m/s): a mix of standing still (half-normal), moving at the class's
 * speed (normal) and, for a share of nonsense speeds, anything. Vehicle has no upper end: faster than its typical speed is as likely as
 * that speed, or a fast train would be nonsense for every class alike. In logs throughout, so that no setting gives a log of 0.
 */
internal fun logSpeedLikelihoods(speed: Double, speedSigma: Double, settings: ClassificationSettings): DoubleArray {
    val standing = ln(2.0) + logNormalDensity(speed, spread(settings.stillSpeedSpreadMetersPerSecond, speedSigma))
    val logNonsense = ln(settings.outlierFraction) - ln(settings.maxSpeedMetersPerSecond)
    val logSense = ln1p(-settings.outlierFraction)

    fun withNonsense(logDensity: Double) = logSum(logSense + logDensity, logNonsense)

    fun moving(type: ClassSpeed, movingSpeed: Double = speed): Double {
        val normal = logNormalDensity(movingSpeed - type.meanMetersPerSecond, spread(type.spreadMetersPerSecond, speedSigma))
        return withNonsense(logSum(ln(type.standstillFraction) + standing, ln1p(-type.standstillFraction) + normal))
    }

    val vehicle = moving(settings.vehicle, movingSpeed = minOf(speed, settings.vehicle.meanMetersPerSecond))
    // In the order of CLASSES.
    return doubleArrayOf(withNonsense(standing), moving(settings.onFoot), moving(settings.bicycle), vehicle)
}

/**
 * ln((c_k + f) / (1 + 4f)) for every class, where c_k is the class's share of the confidences for the four classes and f the [floor];
 * null when the estimate says nothing about them ([confidencePerClass]).
 */
internal fun logEstimateLikelihoods(estimate: ActivityEstimate, floor: Double): DoubleArray? {
    val confidences = estimate.confidencePerClass()
    if (confidences.isEmpty()) return null
    val total = confidences.values.sum().toDouble()
    return DoubleArray(CLASSES.size) { ln(((confidences[CLASSES[it]] ?: 0) / total + floor) / (1 + CLASSES.size * floor)) }
}

private fun spread(a: Double, b: Double): Double = sqrt(a * a + b * b)

private fun logNormalDensity(offset: Double, sigma: Double): Double = -0.5 * (offset / sigma) * (offset / sigma) - ln(sigma * sqrt(2 * PI))

/** ln(e^a + e^b), where either may be minus infinity. */
private fun logSum(a: Double, b: Double): Double {
    val high = maxOf(a, b)
    return if (high == Double.NEGATIVE_INFINITY) high else high + ln1p(exp(minOf(a, b) - high))
}

package com.bagelorb.dudepark.domain.classification

import com.bagelorb.dudepark.core.model.ActivityClass
import kotlin.math.exp
import kotlin.math.expm1
import kotlin.math.ln

/** Two units are at least this far apart, so that a change of class between them is never impossible. */
private const val MIN_STEP_SECONDS = 1.0

/**
 * P(j | k) = e^(−Δt/D) · [j = k] + (1 − e^(−Δt/D)) · Q(k, j). Q(k, k) is a quarter for every class, so that without evidence no class
 * is likelier to last than another; the other three quarters are even over the other classes, except that a direct change between
 * Vehicle and Bicycle is [ClassificationSettings.directRideChange] as likely as another.
 */
internal class Transitions(settings: ClassificationSettings) {
    private val periodSeconds = settings.typicalPeriod.toMillis() / 1000.0
    private val stay = 1.0 / CLASSES.size

    /** ln Q(k, j) for j ≠ k. */
    private val logChange = Array(CLASSES.size) { k ->
        val shares = DoubleArray(CLASSES.size) { j ->
            when {
                j == k -> 0.0
                setOf(CLASSES[j], CLASSES[k]) == RIDES -> settings.directRideChange
                else -> 1.0
            }
        }
        val total = shares.sum()
        DoubleArray(CLASSES.size) { ln((1 - stay) * shares[it] / total) }
    }

    /** The log of the probability of each class after [seconds] in the class with index [from]. */
    fun logFrom(from: Int, seconds: Double): DoubleArray {
        val kept = exp(-seconds / periodSeconds)
        val changed = -expm1(-seconds / periodSeconds)
        val logChanged = ln(changed)
        return DoubleArray(CLASSES.size) { to -> if (to == from) ln(kept + changed * stay) else logChanged + logChange[from][to] }
    }

    private companion object {
        val RIDES = setOf(ActivityClass.VEHICLE, ActivityClass.BICYCLE)
    }
}

/**
 * The likeliest class (an index of [CLASSES]) of each of the units at [middles] (epoch milliseconds, ascending) with [scores], four per
 * unit (Viterbi). Equal scores go to the class first in [CLASSES].
 */
internal fun likeliestClasses(middles: LongArray, scores: DoubleArray, transitions: Transitions, checkCancelled: () -> Unit): IntArray {
    val states = CLASSES.size
    val count = middles.size
    if (count == 0) return IntArray(0)
    val from = ByteArray(count * states)
    var best = scores.copyOfRange(0, states)
    for (i in 1 until count) {
        checkCancelled()
        val seconds = maxOf((middles[i] - middles[i - 1]) / 1000.0, MIN_STEP_SECONDS)
        val steps = Array(states) { transitions.logFrom(it, seconds) }
        val previous = best
        best = DoubleArray(states) { to ->
            var origin = 0
            for (k in 1 until states) if (previous[k] + steps[k][to] > previous[origin] + steps[origin][to]) origin = k
            from[i * states + to] = origin.toByte()
            previous[origin] + steps[origin][to] + scores[i * states + to]
        }
    }
    val path = IntArray(count)
    path[count - 1] = best.indexOfHighest()
    for (i in count - 1 downTo 1) path[i - 1] = from[i * states + path[i]].toInt()
    return path
}

/** The index of the highest value, the first one of equals. */
private fun DoubleArray.indexOfHighest(): Int {
    var highest = 0
    for (i in 1 until size) if (this[i] > this[highest]) highest = i
    return highest
}

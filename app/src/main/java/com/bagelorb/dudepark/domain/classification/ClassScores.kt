package com.bagelorb.dudepark.domain.classification

import com.bagelorb.dudepark.core.model.ActivityClass
import kotlin.math.exp

/**
 * The classes in the order that wins a tie: without evidence nothing moved. Every array with a number per class is in this order.
 */
internal val CLASSES = listOf(ActivityClass.STILL, ActivityClass.ON_FOOT, ActivityClass.BICYCLE, ActivityClass.VEHICLE)

/** A score per class: the weighted log-likelihoods of one piece of evidence, or of several added up. */
class ClassScores internal constructor(private val scores: DoubleArray) {
    operator fun get(activityClass: ActivityClass): Double = scores[CLASSES.indexOf(activityClass)]

    /** The share of each class (softmax of the scores), adding up to 1; even when no class is possible at all. */
    fun shares(): Map<ActivityClass, Double> {
        val highest = scores.max()
        val odds = scores.map { if (highest == Double.NEGATIVE_INFINITY) 1.0 else exp(it - highest) }
        val total = odds.sum()
        return CLASSES.indices.associate { CLASSES[it] to odds[it] / total }
    }
}

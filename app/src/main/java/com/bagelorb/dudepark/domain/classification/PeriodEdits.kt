package com.bagelorb.dudepark.domain.classification

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ClassCorrection

/**
 * How the user can correct [period]: merge it into the period before or after it, by giving it the class of that one
 * ([mergeInto]), or take back the merges that made it what it is ([isMerged]).
 */
data class PeriodEdits(val period: ActivityPeriod, val mergeInto: List<ActivityClass>, val isMerged: Boolean)

/**
 * The edits [period] allows among all [periods] with the [corrections] in force; null when it allows none or is no longer one of
 * them. It only merges with a period it touches: over an untracked piece nothing is known, so nothing would join.
 */
fun periodEdits(period: ActivityPeriod, periods: List<ActivityPeriod>, corrections: List<ClassCorrection>): PeriodEdits? {
    val index = periods.indexOf(period)
    if (index < 0) return null
    val before = periods.getOrNull(index - 1)?.takeIf { it.endMillis == period.startMillis }
    val after = periods.getOrNull(index + 1)?.takeIf { it.startMillis == period.endMillis }
    val mergeInto = listOfNotNull(before, after).map { it.activityClass }.distinct()
    val isMerged = corrections.any { it.startMillis < period.endMillis && it.endMillis > period.startMillis }
    return PeriodEdits(period, mergeInto, isMerged).takeIf { mergeInto.isNotEmpty() || isMerged }
}

/**
 * Gives the tracked [units] that lie at least half in one of the [corrections] its class; the last of these counts. A unit can stick
 * out when the track was detected differently at the time of the correction.
 */
internal fun correct(classes: Array<ActivityClass?>, units: Units, corrections: List<ClassCorrection>) {
    for (correction in corrections) {
        for (unit in classes.indices) {
            val start = units.start[unit]
            val end = units.end[unit]
            val shared = minOf(end, correction.endMillis) - maxOf(start, correction.startMillis)
            if (shared >= 0 && 2 * shared >= end - start && units.isTracked(unit)) classes[unit] = correction.activityClass
        }
    }
}

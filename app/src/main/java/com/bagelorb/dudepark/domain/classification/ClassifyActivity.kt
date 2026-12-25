package com.bagelorb.dudepark.domain.classification

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ClassCorrection
import com.bagelorb.dudepark.domain.detection.TrackPoint

/**
 * Classifies a track: its [points] in time order, as detection found them, with the [estimates] of the same time, sorted by time.
 * Every unit of the track gets the evidence about it, a hidden Markov chain the likeliest classes, and short periods are absorbed
 * (docs/specs/activity-classification.md). Then the [corrections] of the user go over it. Near linear in the points and estimates.
 * [checkCancelled] throws to abandon the work.
 */
fun classifyActivity(
    points: List<TrackPoint>,
    estimates: List<ActivityEstimate>,
    settings: ClassificationSettings,
    corrections: List<ClassCorrection> = emptyList(),
    checkCancelled: () -> Unit = {},
): Classification {
    val units = Units(points, settings)
    val evidence = Evidence(units, estimates, settings)
    val runs = likeliestRuns(units, evidence, settings, checkCancelled)
    absorbShortRuns(runs, units, settings.minPeriod.toMillis(), checkCancelled)

    val classes = arrayOfNulls<ActivityClass>(units.count)
    // A run without a previous one starts a tracked stretch; the runs joined away are not reached from any.
    for (head in runs.filter { it.previous == null }) {
        var run: Run? = head
        while (run != null) {
            classes.fill(CLASSES[run.classIndex], run.first, run.last + 1)
            run = run.next
        }
    }
    correct(classes, units, corrections)
    val periods = ArrayList<ActivityPeriod>()
    classes.forEachIndexed { unit, found -> if (found != null) periods.append(ActivityPeriod(units.start[unit], units.end[unit], found)) }
    return Classification(
        pointClasses = List(points.size) { requireNotNull(classes[2 * it]) },
        pieceClasses = List(maxOf(0, points.size - 1)) { classes[2 * it + 1] },
        periods = periods,
        units = units,
        evidence = evidence,
    )
}

/** The likeliest classes of the tracked units, as runs of one class linked within each tracked stretch. */
private fun likeliestRuns(units: Units, evidence: Evidence, settings: ClassificationSettings, checkCancelled: () -> Unit): List<Run> {
    val tracked = IntArray(units.count) { it }.filter(units::isTracked)
    val scores = DoubleArray(tracked.size * CLASSES.size)
    val own = DoubleArray(CLASSES.size)
    tracked.forEachIndexed { i, unit ->
        checkCancelled()
        own.fill(0.0)
        evidence.add(unit, own)
        own.copyInto(scores, i * CLASSES.size)
    }
    val middles = LongArray(tracked.size) { (units.start[tracked[it]] + units.end[tracked[it]]) / 2 }
    val path = likeliestClasses(middles, scores, Transitions(settings), checkCancelled)

    val runs = ArrayList<Run>()
    tracked.forEachIndexed { i, unit ->
        val last = runs.lastOrNull()?.takeIf { it.last == unit - 1 }
        val evidenceOfUnit = scores.copyOfRange(i * CLASSES.size, (i + 1) * CLASSES.size)
        if (last != null && last.classIndex == path[i]) {
            last.last = unit
            last.scores.add(evidenceOfUnit)
        } else {
            val run = Run(unit, unit, path[i], evidenceOfUnit)
            run.previous = last
            last?.next = run
            runs.add(run)
        }
    }
    return runs
}

/** Adds [period] unless it has no length; one of the same class that it touches grows instead. */
private fun MutableList<ActivityPeriod>.append(period: ActivityPeriod) {
    if (period.endMillis <= period.startMillis) return
    val before = lastOrNull()
    if (before != null && before.activityClass == period.activityClass && before.endMillis == period.startMillis) {
        this[lastIndex] = before.copy(endMillis = period.endMillis)
    } else {
        add(period)
    }
}

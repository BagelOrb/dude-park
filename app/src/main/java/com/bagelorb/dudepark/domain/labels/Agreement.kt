package com.bagelorb.dudepark.domain.labels

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.domain.detection.DetectedSpan

/**
 * What was labelled against what detection says, in millis: per label class the time [detected] in each activity class and the time
 * [notCovered] by any detection item. Equal counts are equal results, so an unchanged state is not emitted again.
 */
data class AgreementResult(
    private val detected: Map<LabelClass, Map<ActivityClass, Long>>,
    private val notCovered: Map<LabelClass, Long>,
) {
    fun millis(label: LabelClass, detected: ActivityClass): Long = this.detected[label]?.get(detected) ?: 0L

    /** The time labelled [label] that no detection item covers. */
    fun notCoveredMillis(label: LabelClass): Long = notCovered[label] ?: 0L

    val notCoveredMillis: Long = LabelClass.entries.sumOf { notCoveredMillis(it) }
    val labelledMillis: Long = notCoveredMillis + LabelClass.entries.sumOf { label -> ActivityClass.entries.sumOf { millis(label, it) } }
    val unknownMillis: Long = LabelClass.entries.sumOf { millis(it, ActivityClass.UNKNOWN) }

    /** The labelled time where detection gives a class (neither Unknown nor not covered). */
    val comparedMillis: Long = labelledMillis - unknownMillis - notCoveredMillis

    /** The compared time where detection's class equals the label's. */
    val agreeingMillis: Long = LabelClass.entries.sumOf { millis(it, it.activityClass) }

    /** The share (0..1) of compared time that agrees, or null: "no labelled time" with nothing to compare, which is not 0 %. */
    val agreement: Double? = if (comparedMillis == 0L) null else agreeingMillis.toDouble() / comparedMillis
}

object Agreement {
    /**
     * The agreement of [labels] with detection's [spans] inside [window]; labels and spans are clipped to it. [spans] must not
     * overlap each other. The caller builds them from the detection the map draws: stationary point or pause, move or line
     * piece by its region class, a recording gap as Unknown.
     */
    fun compute(labels: List<Label>, spans: List<DetectedSpan>, window: TimeWindow): AgreementResult {
        val from = window.fromMillis ?: Long.MIN_VALUE
        val to = window.toMillis ?: Long.MAX_VALUE
        val sorted = spans.sortedBy { it.startMillis }
        val detected = LabelClass.entries.associateWith { ActivityClass.entries.associateWith { 0L }.toMutableMap() }
        val notCovered = LabelClass.entries.associateWith { 0L }.toMutableMap()
        for (label in labels) {
            val start = maxOf(label.startMillis, from)
            val end = minOf(label.endMillis, to)
            if (end <= start) continue
            var covered = 0L
            for (span in sorted) {
                if (span.startMillis >= end) break
                val overlap = minOf(end, span.endMillis) - maxOf(start, span.startMillis)
                if (overlap > 0) {
                    detected.getValue(label.labelClass).merge(span.activityClass, overlap, Long::plus)
                    covered += overlap
                }
            }
            notCovered.merge(label.labelClass, end - start - covered, Long::plus)
        }
        return AgreementResult(detected, notCovered)
    }
}

package com.bagelorb.dudepark.domain.labels

import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.core.model.TimeWindow

/** What detection says about a moment: a class, Unknown, or [NOT_COVERED] (no detection item covers it). */
enum class Detected { VEHICLE, BICYCLE, ON_FOOT, STILL, UNKNOWN, NOT_COVERED }

/** A stretch `[startMillis, endMillis)` that detection gives the class [detected] (never [Detected.NOT_COVERED]); the class the map draws for it. */
data class DetectedSpan(val startMillis: Long, val endMillis: Long, val detected: Detected) {
    init {
        require(detected != Detected.NOT_COVERED) { "a span that covers nothing is just absent" }
    }
}

/** The 4×6 confusion matrix (label class by detected class, in millis) and what follows from it; equal matrices are equal results, so an unchanged state is not emitted again. */
data class AgreementResult(private val matrix: Map<LabelClass, Map<Detected, Long>>) {
    fun millis(label: LabelClass, detected: Detected): Long = matrix[label]?.get(detected) ?: 0L

    val labelledMillis: Long = LabelClass.entries.sumOf { label -> Detected.entries.sumOf { millis(label, it) } }
    val unknownMillis: Long = LabelClass.entries.sumOf { millis(it, Detected.UNKNOWN) }
    val notCoveredMillis: Long = LabelClass.entries.sumOf { millis(it, Detected.NOT_COVERED) }

    /** The labelled time where detection gives a class (neither Unknown nor not covered). */
    val comparedMillis: Long = labelledMillis - unknownMillis - notCoveredMillis

    /** The compared time where detection's class equals the label's. */
    val agreeingMillis: Long = LabelClass.entries.sumOf { millis(it, Detected.valueOf(it.name)) }

    /** The share (0..1) of compared time that agrees, or null: "no labelled time" with nothing to compare, which is not 0 %. */
    val agreement: Double? = if (comparedMillis == 0L) null else agreeingMillis.toDouble() / comparedMillis
}

object Agreement {
    /**
     * The agreement of [labels] with detection's [spans] inside [window]; labels and spans are clipped to it. [spans] must not
     * overlap each other. The caller builds them from the detection the map draws (T23): stationary point or pause, move or line
     * piece by its region class, a recording gap as Unknown.
     */
    fun compute(labels: List<Label>, spans: List<DetectedSpan>, window: TimeWindow): AgreementResult {
        val from = window.fromMillis ?: Long.MIN_VALUE
        val to = window.toMillis ?: Long.MAX_VALUE
        val sorted = spans.sortedBy { it.startMillis }
        val matrix = LabelClass.entries.associateWith { Detected.entries.associateWith { 0L }.toMutableMap() }
        for (label in labels) {
            val start = maxOf(label.startMillis, from)
            val end = minOf(label.endMillis, to)
            if (end <= start) continue
            var covered = 0L
            for (span in sorted) {
                if (span.startMillis >= end) break
                val overlap = minOf(end, span.endMillis) - maxOf(start, span.startMillis)
                if (overlap <= 0) continue
                matrix.getValue(label.labelClass).merge(span.detected, overlap, Long::plus)
                covered += overlap
            }
            matrix.getValue(label.labelClass).merge(Detected.NOT_COVERED, end - start - covered, Long::plus)
        }
        return AgreementResult(matrix)
    }
}

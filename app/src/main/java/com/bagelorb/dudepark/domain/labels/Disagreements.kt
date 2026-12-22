package com.bagelorb.dudepark.domain.labels

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.domain.detection.DetectedSpan

/** A stretch of time `[startMillis, endMillis)`. */
data class Stretch(val startMillis: Long, val endMillis: Long)

/** The labelled stretches where detection gives another class (Unknown and not covered don't count), joined where they touch. */
fun disagreements(labels: List<Label>, spans: List<DetectedSpan>): List<Stretch> {
    val differing = labels.flatMap { label ->
        spans.filter { it.differsFrom(label) }.mapNotNull { span ->
            val start = maxOf(label.startMillis, span.startMillis)
            val end = minOf(label.endMillis, span.endMillis)
            if (end > start) Stretch(start, end) else null
        }
    }.sortedBy { it.startMillis }
    val joined = mutableListOf<Stretch>()
    for (stretch in differing) {
        val last = joined.lastOrNull()
        if (last != null && stretch.startMillis <= last.endMillis) {
            joined[joined.lastIndex] = Stretch(last.startMillis, maxOf(last.endMillis, stretch.endMillis))
        } else {
            joined += stretch
        }
    }
    return joined
}

/** Whether detection gives a class here that is not the labelled one: Unknown never differs. */
private fun DetectedSpan.differsFrom(label: Label) =
    activityClass != ActivityClass.UNKNOWN && activityClass != label.labelClass.activityClass

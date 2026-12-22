package com.bagelorb.dudepark.core.ui

import com.bagelorb.dudepark.core.model.ActivityClass

/** The two line styles of the coloured track (T20); [sampleClass] is the class the legend draws the sample line in. */
enum class LegendLine(val sampleClass: ActivityClass) {
    /** A piece of track with a known class: coloured like its dots. */
    SOLID(ActivityClass.VEHICLE),

    /** A piece of track of class Unknown (or across a gap): grey and dashed. */
    DASHED(ActivityClass.UNKNOWN),
}

/** The swatches of the legend, one per class, in tie-break order. */
fun legendClasses(): List<ActivityClass> = ActivityClass.entries

/** The line samples of the legend. */
fun legendLines(): List<LegendLine> = LegendLine.entries

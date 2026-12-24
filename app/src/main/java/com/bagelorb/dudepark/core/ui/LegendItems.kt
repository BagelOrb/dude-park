package com.bagelorb.dudepark.core.ui

import com.bagelorb.dudepark.core.model.ActivityClass

/** The class of the legend's sample of a track line. */
val LEGEND_LINE_CLASS = ActivityClass.VEHICLE

/** The swatches of the legend, one per class, in tie-break order. */
fun legendClasses(): List<ActivityClass> = ActivityClass.entries

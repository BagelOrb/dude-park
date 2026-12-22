package com.bagelorb.dudepark.core.model

/**
 * The colouring unit for activity: Google's eight types folded into five classes.
 * Declared in tie-break order: when two classes score the same, the earlier one wins. Map filters use the names, so never rename one.
 */
enum class ActivityClass { VEHICLE, BICYCLE, ON_FOOT, STILL, UNKNOWN }

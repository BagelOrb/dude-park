package com.bagelorb.dudepark.core.model

/** A time range in epoch millis, `[fromMillis, toMillis)`; a null bound is open. */
data class TimeWindow(val fromMillis: Long?, val toMillis: Long?)

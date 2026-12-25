package com.bagelorb.dudepark.core.selection

import java.time.Instant

/** A place the map should centre on when it is opened from another screen (the Timeline's *Show on map*), with the time it belongs to. */
data class MapFocus(val latitude: Double, val longitude: Double, val time: Instant)

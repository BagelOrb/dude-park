package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.activity.ActivityUpdates

/** Remembers whether updates are switched on, and how often they were started and stopped. */
class FakeActivityUpdates : ActivityUpdates {
    /** Whether the activity permission is granted; without it a start does nothing. */
    var permitted = true
    var running = false
        private set
    var startCount = 0
        private set
    var stopCount = 0
        private set

    /** The interval of each start, in call order. */
    val startIntervals = mutableListOf<Long>()

    override fun start(intervalMillis: Long): Boolean {
        if (!permitted) return false
        startIntervals += intervalMillis
        running = true
        startCount++
        return true
    }

    override fun stop() {
        running = false
        stopCount++
    }
}

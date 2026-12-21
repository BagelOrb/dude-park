package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.activity.ActivityUpdates

/** Remembers whether updates are switched on, and how often they were started and stopped. */
class FakeActivityUpdates : ActivityUpdates {
    var running = false
        private set
    var startCount = 0
        private set
    var stopCount = 0
        private set

    /** The interval of each start, in call order. */
    val startIntervals = mutableListOf<Long>()

    override fun start(intervalMillis: Long) {
        startIntervals += intervalMillis
        running = true
        startCount++
    }

    override fun stop() {
        running = false
        stopCount++
    }
}

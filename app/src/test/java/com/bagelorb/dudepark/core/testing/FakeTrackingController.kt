package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.feature.tracking.TrackingController

class FakeTrackingController : TrackingController {
    var startCalls = 0
        private set
    var stopCalls = 0
        private set

    var resumeCalls = 0
        private set

    override fun start() {
        startCalls++
    }

    override fun stop() {
        stopCalls++
    }

    override fun resume() {
        resumeCalls++
    }
}

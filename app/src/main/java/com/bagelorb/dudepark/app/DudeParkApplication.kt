package com.bagelorb.dudepark.app

import android.app.Application
import com.bagelorb.dudepark.feature.tracking.LocationRecorder
import com.bagelorb.dudepark.feature.tracking.TrackingHost
import com.bagelorb.dudepark.feature.tracking.TrackingState

class DudeParkApplication :
    Application(),
    TrackingHost {
    lateinit var container: AppContainer
        private set

    override val trackingState: TrackingState get() = container.trackingState
    override val locationRecorder: LocationRecorder get() = container.locationRecorder

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

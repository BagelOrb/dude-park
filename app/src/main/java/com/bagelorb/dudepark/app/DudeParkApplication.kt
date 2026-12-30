package com.bagelorb.dudepark.app

import android.app.Application
import android.content.Context
import com.bagelorb.dudepark.BuildConfig
import com.bagelorb.dudepark.core.exits.CrashLog
import com.bagelorb.dudepark.core.exits.CrashRecorder
import com.bagelorb.dudepark.feature.tracking.BlindWatch
import com.bagelorb.dudepark.feature.tracking.LocationRecorder
import com.bagelorb.dudepark.feature.tracking.TrackingHost
import com.bagelorb.dudepark.feature.tracking.TrackingState
import com.bagelorb.dudepark.feature.tracking.TrackingSwitch
import java.time.Clock

class DudeParkApplication :
    Application(),
    TrackingHost {
    lateinit var container: AppContainer
        private set

    override val trackingState: TrackingState get() = container.trackingState
    override val trackingSwitch: TrackingSwitch get() = container.trackingSwitch
    override val locationRecorder: LocationRecorder get() = container.locationRecorder
    override val blindWatch: BlindWatch get() = container.blindWatch
    override suspend fun outlastRestart() = container.outlastRestart()

    /** The first moment with a context, so that a failure to start the app is recorded too. */
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        CrashRecorder.install(CrashLog.of(this), BuildConfig.VERSION_NAME, Clock.systemUTC())
    }

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

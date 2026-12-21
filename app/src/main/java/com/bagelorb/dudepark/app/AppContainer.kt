package com.bagelorb.dudepark.app

import android.content.Context
import com.bagelorb.dudepark.core.location.GpsLocationSource
import com.bagelorb.dudepark.core.location.LocationSource
import java.time.Clock

/** Manual dependency injection: builds and holds the app's long-lived objects. */
class AppContainer(context: Context) {
    val clock: Clock = Clock.systemUTC()
    val locationSource: LocationSource = GpsLocationSource(context.applicationContext)
}

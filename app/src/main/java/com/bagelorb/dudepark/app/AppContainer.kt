package com.bagelorb.dudepark.app

import android.content.Context
import androidx.room.Room
import com.bagelorb.dudepark.BuildConfig
import com.bagelorb.dudepark.core.activity.ActivityUpdates
import com.bagelorb.dudepark.core.activity.GoogleActivityUpdates
import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.data.LocationFixRepository
import com.bagelorb.dudepark.core.data.RoomActivityEstimateRepository
import com.bagelorb.dudepark.core.data.RoomLocationFixRepository
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.location.FusedLocationSource
import com.bagelorb.dudepark.core.location.LocationSource
import com.bagelorb.dudepark.core.location.AndroidLocationPrerequisites
import com.bagelorb.dudepark.core.location.LocationPrerequisites
import com.bagelorb.dudepark.core.model.AppVersion
import com.bagelorb.dudepark.feature.tracking.LocationRecorder
import com.bagelorb.dudepark.feature.tracking.ServiceTrackingController
import com.bagelorb.dudepark.feature.tracking.TrackingController
import com.bagelorb.dudepark.feature.tracking.TrackingState
import java.time.Clock

/** Manual dependency injection: builds and holds the app's long-lived objects. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val appVersion = AppVersion(BuildConfig.VERSION_NAME, DudeParkDatabase.VERSION)

    val clock: Clock = Clock.systemUTC()
    val locationSource: LocationSource = FusedLocationSource(appContext)

    private val database = Room.databaseBuilder(appContext, DudeParkDatabase::class.java, DudeParkDatabase.FILE_NAME).build()
    val locationFixRepository: LocationFixRepository = RoomLocationFixRepository(database.locationFixDao())

    val activityEstimateRepository: ActivityEstimateRepository = RoomActivityEstimateRepository(database.activityEstimateDao())
    private val activityUpdates: ActivityUpdates = GoogleActivityUpdates(appContext, ActivityEstimateReceiver::class.java)

    val trackingState = TrackingState()
    val locationRecorder = LocationRecorder(locationSource, locationFixRepository, trackingState, activityUpdates)
    val trackingController: TrackingController = ServiceTrackingController(appContext)
    val locationPrerequisites: LocationPrerequisites = AndroidLocationPrerequisites(appContext)
}

package com.bagelorb.dudepark.app

import android.app.NotificationManager
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.domain.parkings.Parking
import com.bagelorb.dudepark.domain.parkings.ParkingSource
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.feature.map.parkings.SystemParkingNotification
import com.bagelorb.dudepark.feature.tracking.FakeHostApplication
import com.bagelorb.dudepark.feature.tracking.TrackingService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The service casts the application to `TrackingHost`, so a wrong application only fails at runtime: run it with the real one. */
@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Android::class)
class TrackingServiceHostTest {
    @Test
    fun theServiceRunsInTheRealApplication() {
        val application = ApplicationProvider.getApplicationContext<DudeParkApplication>()
        val service = Robolectric.buildService(TrackingService::class.java).create().get()
        val stop = Intent(application, TrackingService::class.java).setAction("com.bagelorb.dudepark.action.STOP_TRACKING")

        service.onStartCommand(stop, 0, 1)

        assertTrue(shadowOf(service).isStoppedBySelf)
    }

    // Not the real application: that follows what is parked, so it takes away a notification about a made-up parking.
    @Test
    @Config(application = FakeHostApplication::class)
    fun theNotificationsOfTrackingAndOfAParkingLeaveEachOtherAlone() {
        val application = ApplicationProvider.getApplicationContext<FakeHostApplication>()
        val manager = application.getSystemService(NotificationManager::class.java)
        val parked = SystemParkingNotification(application)
        val service = Robolectric.buildService(TrackingService::class.java).create().get()
        val parking = Parking(ParkingSource.Pin(1), 1_000, Place(52.0, 5.0), Transport.VEHICLE, vehicle = Vehicle(1, Transport.VEHICLE, 0, "Red car"))

        shadowOf(service).setThrowInStartForeground(SecurityException("not from the background"))
        application.trackingSwitch.isOn = true
        service.onStartCommand(null, 0, 1) // can't resume
        parked.show(parking, latest = null, quiet = false, isHeard = true)
        assertEquals(setOf("tracking_problems", "parkings"), manager.activeNotifications.map { it.notification.channelId }.toSet())

        parked.hide()
        assertEquals(listOf("tracking_problems"), manager.activeNotifications.map { it.notification.channelId })
        parked.show(parking, latest = null, quiet = false, isHeard = true)
        shadowOf(service).setThrowInStartForeground(null)
        service.onStartCommand(Intent(application, TrackingService::class.java), 0, 2)

        assertEquals(setOf("tracking", "parkings"), manager.activeNotifications.map { it.notification.channelId }.toSet())
        service.onDestroy()
    }
}

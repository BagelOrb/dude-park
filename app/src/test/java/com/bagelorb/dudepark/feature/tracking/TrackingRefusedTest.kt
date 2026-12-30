package com.bagelorb.dudepark.feature.tracking

import android.Manifest
import android.app.NotificationManager
import android.app.Service
import android.content.ComponentName
import android.content.ContextWrapper
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.testing.TestKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** A start or a resume that Android refuses. */
@RunWith(RobolectricTestRunner::class)
@Config(application = FakeHostApplication::class)
@Category(TestKind.Android::class)
class TrackingRefusedTest {
    private val host = ApplicationProvider.getApplicationContext<FakeHostApplication>()
    private val service = Robolectric.buildService(TrackingService::class.java).create().get()
    private val notifications = host.getSystemService(NotificationManager::class.java)
    private val start = Intent(host, TrackingService::class.java)

    @Before
    fun allowLocation() = shadowOf(host).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)

    @Test
    fun aForegroundStartRefusedForLackOfPermissionReportsPermissionRevoked() {
        shadowOf(host).denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        shadowOf(service).setThrowInStartForeground(SecurityException("revoked"))

        service.onStartCommand(start, 0, 1)

        assertEquals(TrackingFailure.PermissionRevoked, host.trackingState.failure.value)
        assertTrue(shadowOf(service).isStoppedBySelf)
    }

    @Test
    fun aForegroundStartRefusedDespiteThePermissionReportsStartRefused() {
        val refusals = listOf(IllegalStateException("not allowed from the background"), SecurityException("not eligible"))
        val reasons = refusals.mapIndexed { i, refusal ->
            shadowOf(service).setThrowInStartForeground(refusal)
            service.onStartCommand(start, 0, i + 1)
            host.trackingState.failure.value
        }

        assertEquals(listOf(TrackingFailure.StartRefused, TrackingFailure.StartRefused), reasons)
        assertTrue(shadowOf(service).isStoppedBySelf)
    }

    @Test
    fun aRefusedStartRemovesTheNotificationAboutAnEarlierFailure() {
        TrackingNotifications(host).showStopped(TrackingFailure.StorageFailed)
        shadowOf(service).setThrowInStartForeground(IllegalStateException("not allowed"))

        service.onStartCommand(start, 0, 1)

        assertEquals(emptyList<String>(), shownTitles())
    }

    @Test
    fun aStartThatAndroidDoesNotEvenLetReachTheServiceIsReportedInTheAppOnly() {
        TrackingNotifications(host).showStopped(TrackingFailure.StorageFailed)
        val refusing = object : ContextWrapper(host) {
            override fun startForegroundService(service: Intent): ComponentName = error("not allowed")
        }

        ServiceTrackingController(refusing).start()

        assertEquals(TrackingFailure.StartRefused, host.trackingState.failure.value)
        assertEquals(emptyList<String>(), shownTitles())
    }

    @Test
    fun aResumeRefusedBecauseLocationWasRevokedSaysSo() {
        shadowOf(host).denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        shadowOf(service).setThrowInStartForeground(SecurityException("revoked"))

        host.trackingSwitch.isOn = true
        service.onStartCommand(null, 0, 1)

        assertEquals(TrackingFailure.PermissionRevoked, host.trackingState.failure.value)
        val text = shadowOf(shadowOf(notifications).allNotifications.single()).contentText
        assertEquals(host.getString(R.string.home_failure_permission_revoked), text)
    }

    @Test
    fun aRefusedResumeIsReportedWithANotification() {
        shadowOf(service).setThrowInStartForeground(SecurityException("not from the background"))

        host.trackingSwitch.isOn = true
        assertEquals(Service.START_NOT_STICKY, service.onStartCommand(null, 0, 1))

        assertEquals(TrackingFailure.NotResumed, host.trackingState.failure.value)
        assertTrue(shadowOf(service).isStoppedBySelf)
        val notification = shadowOf(notifications).allNotifications.single()
        assertEquals("Tracking has stopped", shadowOf(notification).contentTitle)
    }

    @Test
    fun aRefusedStartLeavesTheSwitchOn() {
        shadowOf(service).setThrowInStartForeground(SecurityException("revoked"))

        service.onStartCommand(start, 0, 1)

        assertTrue(TrackingSwitch.of(host).isOn)
    }

    @Test
    fun aResumeThatAndroidDoesNotEvenLetReachTheServiceIsReportedToo() {
        val refusing = object : ContextWrapper(host) {
            override fun startForegroundService(service: Intent): ComponentName = error("not allowed")
        }

        ServiceTrackingController(refusing).resume()

        assertEquals(TrackingFailure.NotResumed, host.trackingState.failure.value)
        assertEquals(listOf("Tracking has stopped"), shownTitles())
    }

    private fun shownTitles() = shadowOf(notifications).allNotifications.map { shadowOf(it).contentTitle.toString() }
}

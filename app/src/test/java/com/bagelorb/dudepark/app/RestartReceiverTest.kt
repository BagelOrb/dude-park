package com.bagelorb.dudepark.app

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.feature.tracking.TrackingService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Which broadcasts bring tracking back, in the real application. */
@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Android::class)
class RestartReceiverTest {
    private val application = ApplicationProvider.getApplicationContext<DudeParkApplication>()

    private fun receive(action: String) = RestartReceiver().onReceive(application, Intent(action))

    @Test
    fun afterARebootTheServiceIsStartedIfTrackingWasOn() {
        application.container.trackingSwitch.isOn = true

        receive("android.intent.action.BOOT_COMPLETED")

        assertEquals(TrackingService::class.java.name, shadowOf(application).nextStartedService?.component?.className)
    }

    @Test
    fun afterAnUpdateToo() {
        application.container.trackingSwitch.isOn = true

        receive("android.intent.action.MY_PACKAGE_REPLACED")

        assertEquals(TrackingService::class.java.name, shadowOf(application).nextStartedService?.component?.className)
    }

    @Test
    fun withTrackingOffNothingHappens() {
        receive("android.intent.action.BOOT_COMPLETED")

        assertNull(shadowOf(application).nextStartedService)
        assertEquals(0, shadowOf(application.getSystemService(NotificationManager::class.java)).size())
    }

    @Test
    fun anotherBroadcastIsIgnored() {
        application.container.trackingSwitch.isOn = true

        receive("android.intent.action.PACKAGE_REPLACED")

        assertNull(shadowOf(application).nextStartedService)
    }

    @Test
    fun theSystemFindsTheReceiverForBothAndOtherAppsCannotReachIt() {
        val name = ComponentName(application, RestartReceiver::class.java)
        listOf("android.intent.action.BOOT_COMPLETED", "android.intent.action.MY_PACKAGE_REPLACED").forEach { action ->
            val found = application.packageManager.queryBroadcastReceivers(Intent(action).setPackage(application.packageName), 0)
            assertEquals(action, listOf(name.className), found.map { it.activityInfo.name })
        }
        assertFalse(application.packageManager.getReceiverInfo(name, 0).exported)
        val permissions = application.packageManager.getPackageInfo(application.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions
        assertEquals(1, permissions.orEmpty().count { it == "android.permission.RECEIVE_BOOT_COMPLETED" })
    }
}

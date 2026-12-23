package com.bagelorb.dudepark.feature.tracking

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.backup.BackupRefresher
import com.bagelorb.dudepark.core.testing.FakeActivityUpdates
import com.bagelorb.dudepark.core.testing.FakeDatabaseBackup
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeLocationSource
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.testParkPinKeeper
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** An application that offers the service only what [TrackingHost] promises, over fakes. */
class FakeHostApplication :
    Application(),
    TrackingHost {
    override val trackingState = TrackingState()
    override val locationRecorder by lazy {
        val settings = testSettingsRepository()
        val refresher = BackupRefresher(FakeDatabaseBackup(), TestClock(), settings, null) { _, _ -> }
        LocationRecorder(
            FakeLocationSource(), FakeLocRepository(), trackingState, FakeActivityUpdates(), testParkPinKeeper(settings = settings), refresher, settings, { _, _ -> },
        )
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = FakeHostApplication::class)
class TrackingServiceTest {
    private val host = ApplicationProvider.getApplicationContext<FakeHostApplication>()
    private val service = Robolectric.buildService(TrackingService::class.java).create().get()
    private val stop = Intent(host, TrackingService::class.java).setAction("com.bagelorb.dudepark.action.STOP_TRACKING")

    @Test
    fun stopOnAFreshInstanceEntersAndLeavesTheForeground() {
        service.onStartCommand(stop, 0, 1)

        // The removal drops the notification itself, but the id shows that the service entered the foreground.
        assertNotEquals(0, shadowOf(service).lastForegroundNotificationId)
        assertTrue(shadowOf(service).isForegroundStopped)
        assertTrue(shadowOf(service).isStoppedBySelf)
    }

    @Test
    fun aRefusedForegroundStartReportsPermissionRevoked() {
        shadowOf(service).setThrowInStartForeground(SecurityException("revoked"))

        service.onStartCommand(Intent(host, TrackingService::class.java), 0, 1)

        assertEquals(TrackingFailure.PermissionRevoked, host.trackingState.failure.value)
        assertTrue(shadowOf(service).isStoppedBySelf)
    }

    @Test
    fun tappingTheNotificationLaunchesTheAppAsItsIconDoes() {
        service.onStartCommand(Intent(host, TrackingService::class.java), 0, 1)

        val opened = shadowOf(shadowOf(service).lastForegroundNotification.contentIntent).savedIntent
        assertEquals(Intent.ACTION_MAIN, opened.action)
        assertTrue(opened.categories.contains(Intent.CATEGORY_LAUNCHER))
        assertEquals("com.bagelorb.dudepark.app.MainActivity", opened.component?.className)
        assertNull(opened.`package`)
        assertNull(host.trackingState.failure.value)
        service.onDestroy()
    }

    @Test
    fun withoutALauncherActivityTheNotificationHasNoTapAction() {
        val activity = ComponentName(host.packageName, "com.bagelorb.dudepark.app.MainActivity")
        shadowOf(host.packageManager).clearIntentFilterForActivity(activity)

        service.onStartCommand(Intent(host, TrackingService::class.java), 0, 1)

        assertNull(shadowOf(service).lastForegroundNotification.contentIntent)
        service.onDestroy()
    }
}

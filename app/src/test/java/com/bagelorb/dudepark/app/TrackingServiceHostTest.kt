package com.bagelorb.dudepark.app

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.feature.tracking.TrackingService
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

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
}

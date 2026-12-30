package com.bagelorb.dudepark.app

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.feature.tracking.askingForTracking
import com.bagelorb.dudepark.feature.tracking.asksForTracking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Android::class)
class OpenTrackingTest {
    private val app = ApplicationProvider.getApplicationContext<Context>() as DudeParkApplication
    private val asking = Intent(app, MainActivity::class.java).askingForTracking()

    @Test
    fun theIntentOfTheNotificationAsksForTheTrackingScreen() {
        assertTrue(asksForTracking(asking))
        assertFalse(asksForTracking(Intent(app, MainActivity::class.java)))
    }

    @Test
    fun oneReplayedFromTheRecentsListDoesNot() {
        assertFalse(asksForTracking(Intent(asking).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)))
    }

    @Test
    fun theOpenAppTakesTheRequest() {
        val activity = Robolectric.buildActivity(MainActivity::class.java, Intent(app, MainActivity::class.java)).get()

        activity.handle(asking)

        assertTrue(app.container.isTrackingAsked.value)
    }
}

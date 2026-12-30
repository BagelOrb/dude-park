package com.bagelorb.dudepark.app

import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.testing.TestKind
import com.google.android.gms.location.ActivityRecognitionResult
import com.google.android.gms.location.DetectedActivity
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Which estimates the receiver stores, in the real application. Going async is the start of storing one. */
@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Android::class)
class ActivityEstimateReceiverTest {
    private val application = ApplicationProvider.getApplicationContext<DudeParkApplication>()

    private val result = ActivityRecognitionResult(listOf(DetectedActivity(DetectedActivity.STILL, 95)), 1_767_225_600_000L, 1L)
    private val intent = Intent(application, ActivityEstimateReceiver::class.java)
        .putExtra("com.google.android.location.internal.EXTRA_ACTIVITY_RESULT", result)

    @Test
    fun anEstimateIsNotStoredWhenNothingIsRecorded() {
        val receiver = ActivityEstimateReceiver()

        receiver.onReceive(application, intent)

        assertFalse(shadowOf(receiver).wentAsync())
    }

    @Test
    fun anEstimateIsStoredWhileRecording() = runBlocking {
        application.container.trackingState.set(true)

        application.sendBroadcast(intent)
        shadowOf(Looper.getMainLooper()).idle()

        val stored = withTimeout(10_000) { application.container.activityEstimateRepository.observeLatest().filterNotNull().first() }
        assertEquals(mapOf(ActivityType.STILL to 95), stored.confidences)
    }
}

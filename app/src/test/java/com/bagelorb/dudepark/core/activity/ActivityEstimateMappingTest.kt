package com.bagelorb.dudepark.core.activity

import android.content.Intent
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.testing.TestKind
import com.google.android.gms.location.ActivityRecognitionResult
import com.google.android.gms.location.DetectedActivity
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Android::class)
class ActivityEstimateMappingTest {
    private val timeMillis = 1_767_225_600_000L

    @Test
    fun everyActivityTypeMapsToItsOwnConfidence() {
        val detected = listOf(
            DetectedActivity(DetectedActivity.IN_VEHICLE, 1),
            DetectedActivity(DetectedActivity.ON_BICYCLE, 2),
            DetectedActivity(DetectedActivity.ON_FOOT, 3),
            DetectedActivity(DetectedActivity.WALKING, 4),
            DetectedActivity(DetectedActivity.RUNNING, 5),
            DetectedActivity(DetectedActivity.STILL, 6),
            DetectedActivity(DetectedActivity.TILTING, 7),
            DetectedActivity(DetectedActivity.UNKNOWN, 8),
        )

        val estimate = toActivityEstimate(timeMillis, detected)

        assertEquals(
            mapOf(
                ActivityType.IN_VEHICLE to 1, ActivityType.ON_BICYCLE to 2, ActivityType.ON_FOOT to 3, ActivityType.WALKING to 4,
                ActivityType.RUNNING to 5, ActivityType.STILL to 6, ActivityType.TILTING to 7, ActivityType.UNKNOWN to 8,
            ),
            estimate.confidences,
        )
    }

    @Test
    fun theTimeIsTheDetectionTimeInEpochMillis() {
        assertEquals(Instant.ofEpochMilli(timeMillis), toActivityEstimate(timeMillis, emptyList()).time)
    }

    @Test
    fun typesGoogleDidNotReportAreMissing() {
        val estimate = toActivityEstimate(timeMillis, listOf(DetectedActivity(DetectedActivity.STILL, 95)))

        assertEquals(mapOf(ActivityType.STILL to 95), estimate.confidences)
    }

    @Test
    fun activityTypesTheAppDoesNotKnowAreIgnored() {
        val estimate = toActivityEstimate(timeMillis, listOf(DetectedActivity(6, 50), DetectedActivity(DetectedActivity.STILL, 10)))

        assertEquals(mapOf(ActivityType.STILL to 10), estimate.confidences)
    }

    @Test
    fun theHighestConfidenceWinsWhenATypeIsReportedTwice() {
        val estimate = toActivityEstimate(
            timeMillis,
            listOf(DetectedActivity(DetectedActivity.STILL, 10), DetectedActivity(DetectedActivity.STILL, 40)),
        )

        assertEquals(mapOf(ActivityType.STILL to 40), estimate.confidences)
    }

    @Test
    fun anIntentWithAResultBecomesAnEstimate() {
        val result = ActivityRecognitionResult(listOf(DetectedActivity(DetectedActivity.STILL, 95)), timeMillis, 1L)
        val intent = Intent().putExtra("com.google.android.location.internal.EXTRA_ACTIVITY_RESULT", result)

        val estimate = activityEstimateOf(intent)

        assertEquals(Instant.ofEpochMilli(timeMillis), estimate?.time)
        assertEquals(mapOf(ActivityType.STILL to 95), estimate?.confidences)
    }

    @Test
    fun anIntentWithoutAResultIsNoEstimate() {
        assertNull(activityEstimateOf(Intent()))
    }
}

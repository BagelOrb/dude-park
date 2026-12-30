package com.bagelorb.dudepark.core.location

import com.bagelorb.dudepark.core.testing.TestKind
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.Priority
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What Play services is asked for. That it does so is only seen on a phone. */
@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Android::class)
class LocationRequestTest {
    @Test
    fun anUrgentPollWantsAFreshLocOfTheGps() {
        val request = locationRequestOf(Poll(60_000))

        assertEquals(Priority.PRIORITY_HIGH_ACCURACY, request.priority)
        assertEquals(60_000L, request.intervalMillis)
        assertEquals(60_000L, request.minUpdateIntervalMillis)
        assertEquals(0L, request.maxUpdateAgeMillis)
    }

    @Test
    fun aSparsePollTakesWhatOthersMakeThePhoneFindAndNeverWaitsToDeliver() {
        val request: LocationRequest = locationRequestOf(Poll(120_000, minIntervalMillis = 60_000, needsGps = false, isUrgent = false))

        assertEquals(Priority.PRIORITY_BALANCED_POWER_ACCURACY, request.priority)
        assertEquals(120_000L, request.intervalMillis)
        assertEquals(60_000L, request.minUpdateIntervalMillis)
        assertEquals(120_000L, request.maxUpdateAgeMillis)
        assertEquals(false, request.isBatched)
    }
}

package com.bagelorb.dudepark.core.location

import android.location.Location
import com.bagelorb.dudepark.core.model.LocExtra
import com.bagelorb.dudepark.core.testing.TestKind
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** `Location.toLoc()` on the Android `Location` class (Robolectric supplies it). */
@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Android::class)
class LocationMappingTest {
    @Test
    fun fullLocationKeepsEveryValue() {
        val location = Location("gps").apply {
            latitude = 52.370216
            longitude = 4.895168
            accuracy = 3.5f
            altitude = 12.25
            speed = 1.5f
            bearing = 270f
            speedAccuracyMetersPerSecond = 0.5f
            time = 1_767_261_967_089L
        }

        val loc = location.toLoc()

        assertEquals(52.370216, loc.latitude, 0.0)
        assertEquals(4.895168, loc.longitude, 0.0)
        assertEquals(3.5f, loc.accuracyMeters)
        assertEquals(12.25, loc.altitudeMeters)
        assertEquals(1.5f, loc.speedMetersPerSecond)
        assertEquals(270f, loc.bearingDegrees)
        assertEquals(Instant.parse("2026-01-01T10:06:07.089Z"), loc.time)
        assertEquals("gps", loc.provider)
        assertEquals(LocExtra(0.5f), loc.extra)
    }

    /** Android knows a speed's accuracy from 8.0 on; asking an older one would crash. */
    @Test
    @Config(sdk = [25])
    fun beforeAndroid8ALocHasNoExtraInfo() {
        val location = Location("gps").apply {
            speed = 1.5f
            time = 1_000L
        }

        assertNull(location.toLoc().extra)
    }

    @Test
    fun valuesTheProviderDidNotReportBecomeNull() {
        val location = Location("fused").apply {
            latitude = 1.0
            longitude = 2.0
            time = 1_000L
        }

        val loc = location.toLoc()

        assertNull(loc.accuracyMeters)
        assertNull(loc.altitudeMeters)
        assertNull(loc.speedMetersPerSecond)
        assertNull(loc.bearingDegrees)
        assertNull(loc.extra)
        assertEquals("fused", loc.provider)
    }
}

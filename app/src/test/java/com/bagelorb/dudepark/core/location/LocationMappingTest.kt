package com.bagelorb.dudepark.core.location

import android.location.Location
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** `Location.toLocationFix()` on the Android `Location` class (Robolectric supplies it). */
@RunWith(RobolectricTestRunner::class)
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
            time = 1_767_261_967_089L
        }

        val fix = location.toLocationFix()

        assertEquals(52.370216, fix.latitude, 0.0)
        assertEquals(4.895168, fix.longitude, 0.0)
        assertEquals(3.5f, fix.accuracyMeters)
        assertEquals(12.25, fix.altitudeMeters)
        assertEquals(1.5f, fix.speedMetersPerSecond)
        assertEquals(270f, fix.bearingDegrees)
        assertEquals(Instant.parse("2026-01-01T10:06:07.089Z"), fix.time)
        assertEquals("gps", fix.provider)
    }

    @Test
    fun valuesTheProviderDidNotReportBecomeNull() {
        val location = Location("fused").apply {
            latitude = 1.0
            longitude = 2.0
            time = 1_000L
        }

        val fix = location.toLocationFix()

        assertNull(fix.accuracyMeters)
        assertNull(fix.altitudeMeters)
        assertNull(fix.speedMetersPerSecond)
        assertNull(fix.bearingDegrees)
        assertEquals("fused", fix.provider)
    }
}

package com.bagelorb.dudepark.feature.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrackGeometryTest {
    private val track = listOf(stop(0, 100, 52.0), loc(200, 52.01), loc(300, 52.02))

    @Test
    fun theCursorStaysAtAStopForItsWholePeriod() {
        assertEquals(GeoPoint(52.0, 5.0), cursorAt(track, 50_000))
        assertEquals(GeoPoint(52.0, 5.0), cursorAt(track, 100_000))
    }

    @Test
    fun theCursorIsInterpolatedByTimeBetweenTwoPoints() {
        assertEquals(52.005, cursorAt(track, 150_000)!!.latitude, 1e-9)
        assertEquals(52.015, cursorAt(track, 250_000)!!.latitude, 1e-9)
    }

    @Test
    fun theCursorIsClampedToTheEndsAndNullWithoutPoints() {
        assertEquals(52.0, cursorAt(track, -5)!!.latitude, 0.0)
        assertEquals(52.02, cursorAt(track, 999_000)!!.latitude, 0.0)
        assertNull(cursorAt(emptyList(), 0))
    }

    @Test
    fun aSliceRunsFromTheStartThroughThePointsToTheEnd() {
        val slice = trackSlice(track, 150_000, 250_000)

        assertEquals(listOf(52.005, 52.01, 52.015), slice.map { Math.round(it.latitude * 1000) / 1000.0 })
    }

    @Test
    fun aSliceInsideAStopIsOnePosition() {
        assertEquals(listOf(GeoPoint(52.0, 5.0)), trackSlice(track, 10_000, 90_000))
    }

    @Test
    fun aSliceOutsideTheTrackIsEmpty() {
        assertEquals(emptyList<GeoPoint>(), trackSlice(track, 400_000, 500_000))
        assertEquals(emptyList<GeoPoint>(), trackSlice(emptyList(), 0, 500_000))
    }
}

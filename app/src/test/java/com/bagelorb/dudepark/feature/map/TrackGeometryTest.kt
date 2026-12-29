package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.testing.TestKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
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

        assertEquals(listOf(52.005, 52.01, 52.015), slice.single().map { Math.round(it.latitude * 1000) / 1000.0 })
    }

    @Test
    fun aSliceInsideAStopIsOnePosition() {
        assertEquals(listOf(listOf(GeoPoint(52.0, 5.0))), trackSlice(track, 10_000, 90_000))
    }

    @Test
    fun aSliceOutsideTheTrackIsEmpty() {
        assertEquals(emptyList<List<GeoPoint>>(), trackSlice(track, 400_000, 500_000))
        assertEquals(emptyList<List<GeoPoint>>(), trackSlice(emptyList(), 0, 500_000))
    }

    /** A stop, then nothing from 100 to 900 s: the piece between is untracked. */
    private val gapped = listOf(stop(0, 100, 52.0).copy(untrackedAfter = true), loc(900, 52.01), loc(1000, 52.02))

    @Test
    fun theCursorWaitsWhereTheTrackStoppedOverAnUntrackedTime() {
        assertEquals(GeoPoint(52.0, 5.0), cursorAt(gapped, 500_000))
        assertEquals(GeoPoint(52.01, 5.0), cursorAt(gapped, 900_000))
    }

    @Test
    fun aSliceHasOnePathPerTrackedStretchAndNoneAcrossAnUntrackedPiece() {
        assertEquals(
            listOf(listOf(GeoPoint(52.0, 5.0)), listOf(GeoPoint(52.01, 5.0), GeoPoint(52.02, 5.0))),
            trackSlice(gapped, 50_000, 1_000_000),
        )
        assertEquals(emptyList<List<GeoPoint>>(), trackSlice(gapped, 200_000, 800_000))
    }
}

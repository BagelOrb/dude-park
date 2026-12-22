package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.labels.Selection
import com.bagelorb.dudepark.core.labels.SelectionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SelectionsTest {
    private val points = listOf(stop(0, 100, 52.0), loc(200, 52.01), loc(300, 52.02))

    @Test
    fun aTappedLocSelectsItsMomentAndPlace() {
        assertEquals(Selection(200_000, 200_000, SelectionKind.LOC, 52.01, 5.0), selectionOf(points[1]))
    }

    @Test
    fun aTappedStopSelectsItsPeriodAndMeanPosition() {
        assertEquals(Selection(0, 100_000, SelectionKind.STOP, 52.0, 5.0), selectionOf(points[0]))
    }

    @Test
    fun aTappedLinePieceSelectsFromTheFirstPointsEndToTheSecondsStart() {
        assertEquals(Selection(100_000, 200_000, SelectionKind.LINE), selectionOfPiece(points, 0))
        assertNull(selectionOfPiece(points, 2))
    }

    @Test
    fun theNearestPointIsFoundByDistanceWithinALimit() {
        assertEquals(1, nearestPointIndex(points, GeoPoint(52.0099, 5.0)))
        assertNull(nearestPointIndex(points, GeoPoint(52.5, 5.0), maxMeters = 100.0))
        assertNull(nearestPointIndex(emptyList(), GeoPoint(52.0, 5.0)))
    }

    @Test
    fun aDragSelectsFromTheLocAtThePressToTheLocAtTheReleaseInEitherOrder() {
        assertEquals(Selection(0, 300_000, SelectionKind.RANGE), dragSelection(points[0], points[2]))
        assertEquals(Selection(0, 300_000, SelectionKind.RANGE), dragSelection(points[2], points[0]))
    }

    @Test
    fun aRangeWithinOneStopIsTheStopsWholePeriod() {
        assertEquals(Selection(0, 100_000, SelectionKind.RANGE), dragSelection(points[0], points[0]))
    }

    @Test
    fun theHandlesSelectInEitherOrder() {
        assertEquals(Selection(5, 9, SelectionKind.RANGE), rangeSelection(9, 5))
    }
}

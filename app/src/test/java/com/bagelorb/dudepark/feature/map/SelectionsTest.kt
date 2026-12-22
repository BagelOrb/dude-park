package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.labels.Selection
import com.bagelorb.dudepark.core.labels.SelectionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    @Test
    fun withoutASelectionNothingIsDimmed() {
        assertTrue(dotInSelection(0, 0, null))
        assertTrue(pieceInSelection(0, 5, null))
    }

    @Test
    fun aDotIsInsideWhenItsTimeTouchesTheSelection() {
        val selection = rangeSelection(100, 200)

        assertTrue(dotInSelection(100, 100, selection))
        assertTrue(dotInSelection(0, 150, selection)) // a stop that began before it
        assertFalse(dotInSelection(201, 201, selection))
    }

    @Test
    fun aLinePieceIsInsideOnlyWhenItSharesTimeWithTheSelection() {
        val selection = rangeSelection(100, 200)

        assertTrue(pieceInSelection(100, 200, selection))
        assertTrue(pieceInSelection(150, 250, selection))
        assertFalse(pieceInSelection(0, 100, selection)) // only touches
        assertFalse(pieceInSelection(200, 300, selection))
    }

    @Test
    fun outsideTheSelectionIsDimmed() {
        assertEquals(1f, selectionOpacity(true))
        assertEquals(DIMMED_OPACITY, selectionOpacity(false))
    }
}

package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.core.selection.SelectionKind
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.domain.detection.TrackMove
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class SelectionsTest {
    private val points = listOf(stop(0, 100, 52.0), loc(200, 52.01), loc(300, 52.02))

    @Test
    fun aTappedLocSelectsItsMomentAndPlace() {
        assertEquals(Selection(200_000, 200_000, SelectionKind.LOC, 52.01, 5.0, accuracyMeters = 5f), selectionOf(points[1]))
    }

    @Test
    fun aTappedStopSelectsItsPeriodAndMeanPosition() {
        assertEquals(Selection(0, 100_000, SelectionKind.STOP, 52.0, 5.0, accuracyMeters = 5f), selectionOf(points[0]))
    }

    @Test
    fun theCardIsThatOfTheDotTheSelectionWasMadeFrom() {
        val within = listOf(stop(0, 100, 52.0), loc(0, 52.01), loc(200, 52.02))

        assertEquals(within[0], selectedPoint(within, selectionOf(within[0])))
        assertEquals(within[1], selectedPoint(within, selectionOf(within[1])))
        assertEquals(within[2], selectedPoint(within, selectionOf(within[2])))
    }

    @Test
    fun aStopThatGrowsKeepsItsCard() {
        val selection = selectionOf(stop(0, 100))
        val grown = stop(0, 160)

        assertEquals(grown, selectedPoint(listOf(grown, loc(200)), selection))
    }

    @Test
    fun otherSelectionsHaveNoCard() {
        assertNull(selectedPoint(points, null))
        assertNull(selectedPoint(points, Selection(0, 100_000, SelectionKind.RANGE)))
        assertNull(selectedPoint(points, Selection(200_000, 200_000, SelectionKind.LINE)))
        assertNull(selectedPoint(points, Selection(999_000, 999_000, SelectionKind.LOC)))
    }

    @Test
    fun aTappedParkingMarkIsNotShownForTheSameIdInAnotherLog() {
        val mark = ParkingMark(3, 0, 52.0, 5.0, null, 0)
        val export = Any()

        assertEquals(mark, shownMark(listOf(mark), TappedMark(3, logTag(null)), null))
        assertEquals(mark, shownMark(listOf(mark), TappedMark(3, logTag(export)), export))
        assertNull(shownMark(listOf(mark), TappedMark(3, logTag(null)), export))
        assertNull(shownMark(listOf(mark), TappedMark(3, logTag(export)), null))
        assertNull(shownMark(listOf(mark), TappedMark(4, logTag(null)), null))
    }

    @Test
    fun aTappedLinePieceSelectsFromTheFirstPointsEndToTheSecondsStart() {
        val drawn = features(points, ActivityClass.STILL, ActivityClass.STILL)

        assertEquals(Selection(100_000, 200_000, SelectionKind.LINE, tappedMillis = 150_000), selectionOfPiece(drawn, 0))
        assertNull(selectionOfPiece(drawn, 2))
    }

    @Test
    fun aTappedLinePieceOfAMoveSelectsTheMovesSpan() {
        val walk = move(200, 320)
        val track = listOf(stop(0, 100), loc(200, move = walk), loc(260, move = walk), loc(320, move = walk))
        val drawn = MapFeatures(
            track,
            listOf(piece(track, 0), piece(track, 1, walk), piece(track, 2, walk)),
            camera = CameraTarget.Default,
        )

        assertEquals(Selection(100_000, 200_000, SelectionKind.LINE, tappedMillis = 150_000), selectionOfPiece(drawn, 0))
        assertEquals(Selection(200_000, 320_000, SelectionKind.MOVE, tappedMillis = 230_000), selectionOfPiece(drawn, 1))
        assertEquals(Selection(200_000, 320_000, SelectionKind.MOVE, tappedMillis = 290_000), selectionOfPiece(drawn, 2))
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
    fun aTappedParkingMarkWinsOverADotAndALine() {
        val hit = tapResult(features(points, ActivityClass.STILL, ActivityClass.STILL), pin = null, mark = 7, dot = { 1 }, line = { 0 })

        assertEquals(TapResult(mark = 7), hit)
        assertTrue(hit.consumed)
    }

    @Test
    fun aTappedDotWinsOverALine() {
        val drawn = features(points, ActivityClass.STILL, ActivityClass.STILL)

        assertEquals(TapResult(point = points[1], selection = selectionOf(points[1])), tapResult(drawn, null, null, { 1 }, { 0 }))
    }

    @Test
    fun aTappedLineSelectsItsPiece() {
        val drawn = features(points, ActivityClass.STILL, ActivityClass.STILL)

        assertEquals(TapResult(selection = selectionOfPiece(drawn, 0)), tapResult(drawn, null, null, { null }, { 0 }))
    }

    @Test
    fun aTapOnNothingSelectsNothing() {
        val empty = tapResult(null, null, null, { null }, { null })

        assertEquals(TapResult(), empty)
        assertFalse(empty.consumed)
        assertEquals(TapResult(), tapResult(null, null, null, { 0 }, { 0 }))
    }

    private fun piece(track: List<MapPoint>, i: Int, move: TrackMove? = null) =
        LinePiece(track[i].position, track[i + 1].position, ActivityClass.STILL, move)

    @Test
    fun theHandlesSelectInEitherOrder() {
        assertEquals(Selection(5, 9, SelectionKind.RANGE), rangeSelection(9, 5))
    }

    @Test
    fun aParkPinWinsOverEverythingUnderIt() {
        val hit = tapResult(null, pin = 3, mark = 7, dot = { 1 }, line = { 0 })

        assertEquals(TapResult(pin = 3), hit)
        assertEquals(true, hit.consumed)
    }
}

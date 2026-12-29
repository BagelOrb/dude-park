package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.selection.MapFocus
import com.bagelorb.dudepark.core.selection.MapRequest
import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.core.selection.SelectionKind
import com.bagelorb.dudepark.core.testing.TestKind
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class MapCameraTest {
    private val points = listOf(loc(0, 52.0), loc(100, 52.1), loc(200, 52.2))
    private val fit = CameraTarget.Fit(52.0, 5.0, 52.2, 5.0)
    private val window = MapWindowKey(TimeFilter.All, null)
    private val today = MapWindowKey(TimeFilter.Today, null)
    private val cursor = GeoPoint(52.05, 5.0)
    private val newest = GeoPoint(52.2, 5.0)
    private val place = MapRequest.Place(MapFocus(51.0, 4.0, Instant.ofEpochSecond(100)))
    private val placeShown = CameraMove.Show(CameraTarget.Single(GeoPoint(51.0, 4.0)))
    private val camera = MapCamera()

    private fun input(
        window: MapWindowKey? = this.window,
        windowIsCurrent: Boolean = true,
        overview: CameraTarget = fit,
        points: List<MapPoint> = this.points,
        cursor: GeoPoint? = null,
        playing: Boolean = false,
        follow: GeoPoint? = null,
        request: MapRequest? = null,
    ) = CameraInput(window, windowIsCurrent, overview, points, cursor, playing, follow, request)

    private fun empty(window: MapWindowKey = today, request: MapRequest? = null) =
        input(window = window, overview = CameraTarget.Default, points = emptyList(), request = request)

    /** A camera that has already fitted [window]. */
    private fun fitted() = camera.also { it.next(input()) }

    private fun moves(input: CameraInput) = camera.next(input).moves

    // The fit, once per window.

    @Test
    fun theFirstFeaturesWithLocsFitTheCamera() {
        assertEquals(listOf(CameraMove.Show(fit)), moves(input()))
    }

    @Test
    fun newLocsInTheSameWindowLeaveTheCameraAlone() {
        fitted()

        assertEquals(emptyList<CameraMove>(), moves(input(overview = CameraTarget.Fit(1.0, 2.0, 3.0, 4.0), points = points + loc(300, 52.3))))
    }

    @Test
    fun aChangedTimeFilterFitsAgain() {
        fitted()

        assertEquals(listOf(CameraMove.Show(fit)), moves(input(window = today)))
    }

    @Test
    fun theSameFilterWithAnotherLogFitsAgain() {
        fitted()

        assertEquals(listOf(CameraMove.Show(fit)), moves(input(window = MapWindowKey(TimeFilter.All, "export"))))
        assertEquals(listOf(CameraMove.Show(fit)), moves(input()))
    }

    @Test
    fun aChangedTimeFilterWithoutLocsKeepsTheCamera() {
        fitted()

        assertEquals(emptyList<CameraMove>(), moves(empty()))
    }

    @Test
    fun goingBackFromAnEmptyWindowDoesNotFitAgain() {
        fitted()
        moves(empty())

        assertEquals(emptyList<CameraMove>(), moves(input()))
    }

    @Test
    fun anEmptyLogShowsTheDefaultViewOnce() {
        assertEquals(listOf(CameraMove.Show(CameraTarget.Default)), moves(empty()))
        assertEquals(emptyList<CameraMove>(), moves(empty()))
        assertEquals(emptyList<CameraMove>(), moves(empty(window = window)))
    }

    @Test
    fun aLocAfterAnEmptyWindowFitsTheCamera() {
        moves(empty())

        assertEquals(listOf(CameraMove.Show(fit)), moves(input(window = today)))
    }

    @Test
    fun aNullWindowDoesNothing() {
        val step = camera.next(input(window = null, cursor = cursor, playing = true, follow = newest, request = place))

        assertEquals(CameraStep(emptyList()), step)
        assertEquals(listOf(CameraMove.Show(fit)), moves(input())) // and nothing was marked as done
    }

    // Requests.

    @Test
    fun aRequestWaitsForTheWindowOfTheChosenTimeRange() {
        val waiting = camera.next(input(windowIsCurrent = false, request = place))

        assertEquals(listOf(CameraMove.Show(fit)), waiting.moves)
        assertNull(waiting.handled)
        assertFalse(waiting.taken)

        val step = camera.next(input(window = today, request = place))

        assertEquals(listOf(CameraMove.Show(fit), placeShown), step.moves)
        assertSame(place, step.handled)
        assertTrue(step.taken)
    }

    @Test
    fun aPlaceOnAnEmptyWindowIsShownAndMarksItFitted() {
        val step = camera.next(empty(request = place))

        assertEquals(placeShown, step.moves.last())
        assertTrue(step.taken)
        assertEquals(emptyList<CameraMove>(), moves(input(window = today)))
    }

    @Test
    fun aRequestOnAFittedWindowOnlyMovesToItsTarget() {
        fitted()

        assertEquals(listOf(placeShown), moves(input(request = place)))
    }

    @Test
    fun showingASelectionFitsItsTrack() {
        fitted()
        val request = MapRequest.ShowSelection(Selection(0, 100_000, SelectionKind.RANGE), 200_000)

        assertEquals(listOf(CameraMove.Show(CameraTarget.Fit(52.0, 5.0, 52.1, 5.0))), moves(input(request = request)))
    }

    @Test
    fun aSelectionWithoutTrackGoesToThePlayhead() {
        fitted()
        val request = MapRequest.ShowSelection(Selection(900_000, 901_000, SelectionKind.RANGE), 100_000)

        assertEquals(listOf(CameraMove.Show(CameraTarget.Single(GeoPoint(52.1, 5.0)))), moves(input(request = request)))
    }

    @Test
    fun showingWithoutSelectionGoesToThePlayhead() {
        fitted()

        val request = MapRequest.ShowSelection(null, 100_000)

        assertEquals(listOf(CameraMove.Show(CameraTarget.Single(GeoPoint(52.1, 5.0)))), moves(input(request = request)))
    }

    @Test
    fun aRequestWithoutTargetIsDroppedAndTakesNothingOver() {
        val targetless = listOf(
            MapRequest.ShowSelection(null, null),
            MapRequest.ShowSelection(Selection(900_000, 901_000, SelectionKind.RANGE), null),
        )
        fitted()
        targetless.forEach {
            val step = camera.next(input(request = it, follow = newest))

            assertEquals(listOf(CameraMove.Centre(newest)), step.moves)
            assertSame(it, step.handled)
            assertFalse(step.taken)
        }
        val noLocs = camera.next(empty(window = window, request = MapRequest.ShowPlayhead(100_000)))
        assertEquals(CameraStep(emptyList(), noLocs.handled, taken = false), noLocs)
    }

    @Test
    fun aRequestWithoutTargetMarksNoWindowFitted() {
        camera.next(empty(request = MapRequest.ShowPlayhead(0)))

        assertEquals(listOf(CameraMove.Show(fit)), moves(input(window = today)))
    }

    @Test
    fun previousAndNextKeepTheZoom() {
        fitted()

        val step = camera.next(input(request = MapRequest.ShowPlayhead(100_000)))

        assertEquals(listOf(CameraMove.Centre(GeoPoint(52.1, 5.0))), step.moves)
        assertTrue(step.taken)
    }

    @Test
    fun myLocationIsShownCloseUpAlsoOnAnEmptyWindow() {
        val step = camera.next(empty(request = MapRequest.MyLocation(51.0, 4.0)))

        assertEquals(CameraMove.CloseUp(GeoPoint(51.0, 4.0)), step.moves.last())
        assertTrue(step.taken)
    }

    // Priority: request, then playback, then follow live; a new window is fitted first.

    @Test
    fun aRequestBeatsPlayback() {
        fitted()

        assertEquals(listOf(placeShown), moves(input(cursor = cursor, playing = true, request = place)))
    }

    @Test
    fun aRequestBeatsFollowLive() {
        fitted()

        assertEquals(listOf(placeShown), moves(input(follow = newest, request = place)))
    }

    @Test
    fun playbackBeatsFollowLive() {
        fitted()

        assertEquals(listOf(CameraMove.Centre(cursor)), moves(input(cursor = cursor, playing = true, follow = newest)))
    }

    @Test
    fun aFitWhileFollowingThenCentresOnTheNewestLoc() {
        assertEquals(listOf(CameraMove.Show(fit), CameraMove.Centre(newest)), moves(input(follow = newest)))
    }

    @Test
    fun aPausedCursorGivesNoMove() {
        fitted()

        assertEquals(emptyList<CameraMove>(), moves(input(cursor = cursor, playing = false)))
    }

    @Test
    fun aNewMapOfTheSameWindowGivesNoFit() {
        fitted()

        assertEquals(emptyList<CameraMove>(), moves(input()))
    }
}

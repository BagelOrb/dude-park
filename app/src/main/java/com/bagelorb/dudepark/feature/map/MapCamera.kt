package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.selection.MapRequest

/** What the camera is fitted once for: a time range of one log ([log] is null for the user's own). */
data class MapWindowKey(val time: TimeFilter, val log: Any?)

/** One moment of everything the camera depends on. */
data class CameraInput(
    /** What [overview] and [points] are of; null until the log has been read. */
    val window: MapWindowKey?,
    /** Whether [window] is the one chosen now: a request waits until it is. */
    val windowIsCurrent: Boolean,
    /** Where to look to see all of [points]. */
    val overview: CameraTarget,
    val points: List<MapPoint>,
    /** The place at the playhead; null while it hasn't been moved. */
    val cursor: GeoPoint?,
    val playing: Boolean,
    /** The newest loc, while tracking and following it. */
    val follow: GeoPoint?,
    val request: MapRequest?,
)

sealed interface CameraMove {
    /** Go to [target], at the zoom it asks for. */
    data class Show(val target: CameraTarget) : CameraMove

    /** Centre on [on], keeping the zoom. */
    data class Centre(val on: GeoPoint) : CameraMove

    /** Centre on [on], zooming in to street level from further out; closer by, the zoom stays. */
    data class CloseUp(val on: GeoPoint) : CameraMove
}

/**
 * The [moves] to make, in order, and the request that is thereby [handled] (to be cleared). [taken] says that the request had a
 * target: the camera went there, so following and playback stop.
 */
data class CameraStep(val moves: List<CameraMove>, val handled: MapRequest? = null, val taken: Boolean = false)

/** Where the camera was. */
data class CameraPlace(val latitude: Double, val longitude: Double, val zoom: Double, val bearing: Double, val tilt: Double)

/**
 * Who moves the camera. A new window is fitted first; on top of that moves one of a request, else the playback, else following
 * the newest loc. What the fingers do is the user's own. It outlives the map, so it remembers what it has fitted and where the
 * camera was. Not thread safe: use it from the main thread.
 */
class MapCamera {
    /** Where the camera was last seen, to put a new map back there. */
    var place: CameraPlace? = null

    /** The window last fitted, so that panning isn't undone by every new loc. */
    private var fittedFor: MapWindowKey? = null

    /** Whether the camera was ever given a view. */
    private var placed = false

    fun next(input: CameraInput): CameraStep {
        val window = input.window ?: return CameraStep(emptyList())
        val fit = fit(window, input.overview)
        val request = input.request?.takeIf { input.windowIsCurrent }
        val asked = request?.let { move(it, input.points) }
        if (asked != null) markFitted(window)
        val on = asked
            ?: input.cursor?.takeIf { input.playing }?.let(CameraMove::Centre)
            ?: input.follow?.let(CameraMove::Centre)
        return CameraStep(listOfNotNull(fit, on), handled = request, taken = asked != null)
    }

    // A window without locs leaves the camera where it is, except that the very first view shows the default.
    private fun fit(window: MapWindowKey, overview: CameraTarget): CameraMove? {
        if (fittedFor == window) return null
        if (overview != CameraTarget.Default) {
            markFitted(window)
        } else if (placed) {
            return null
        } else {
            placed = true // not fitted: the first loc still is
        }
        return CameraMove.Show(overview)
    }

    private fun markFitted(window: MapWindowKey) {
        fittedFor = window
        placed = true
    }

    /** Where [request] goes; null when there is nothing to show for it. */
    private fun move(request: MapRequest, points: List<MapPoint>): CameraMove? = when (request) {
        is MapRequest.Place -> CameraMove.Show(CameraTarget.Single(GeoPoint(request.focus.latitude, request.focus.longitude)))
        is MapRequest.ShowSelection -> {
            val target = request.selection?.let { selectionCamera(points, it) }
                ?: request.playheadMillis?.let { cursorAt(points, it) }?.let { CameraTarget.Single(it) }
            target?.let(CameraMove::Show)
        }
        is MapRequest.ShowPlayhead -> cursorAt(points, request.timeMillis)?.let(CameraMove::Centre)
        is MapRequest.MyLocation -> CameraMove.CloseUp(GeoPoint(request.latitude, request.longitude))
    }
}

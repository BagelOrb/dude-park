package com.bagelorb.dudepark.core.selection

/**
 * What the Map is asked to move its camera to. A request carries what it was made with, so it is never answered with an older
 * selection or playhead. These are plain classes on purpose: each request is new, and clearing one compares identity.
 */
sealed interface MapRequest {
    /** A loc or stop of the Timeline, at street level. */
    class Place(val focus: MapFocus) : MapRequest

    /** The track of [selection], else the place at [playheadMillis]. */
    class ShowSelection(val selection: Selection?, val playheadMillis: Long?) : MapRequest

    /** The place at [timeMillis], keeping the zoom: previous and next. */
    class ShowPlayhead(val timeMillis: Long) : MapRequest

    /** Where the phone is, close up. */
    class MyLocation(val latitude: Double, val longitude: Double) : MapRequest
}

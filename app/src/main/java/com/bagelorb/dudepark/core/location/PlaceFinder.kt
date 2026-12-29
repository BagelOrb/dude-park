package com.bagelorb.dudepark.core.location

import com.bagelorb.dudepark.domain.pins.Place

/** Looks up addresses and names of places. Adapters turn platform failures into [PlaceAnswer]s. */
interface PlaceFinder {
    /** Where [text] is, as the best match; suspends until the answer is there and is cancellable. */
    suspend fun find(text: String): PlaceAnswer
}

sealed interface PlaceAnswer {
    /** [isExact] is true for an address or something in a street, false for a town or area, of which [place] is the middle. */
    data class Found(val place: Place, val isExact: Boolean) : PlaceAnswer

    data object NotFound : PlaceAnswer

    /** It couldn't be looked up, mostly for want of a connection. */
    data object Unavailable : PlaceAnswer
}

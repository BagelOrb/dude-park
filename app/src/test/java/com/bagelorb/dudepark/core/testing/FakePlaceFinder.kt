package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.location.PlaceAnswer
import com.bagelorb.dudepark.core.location.PlaceFinder
import kotlinx.coroutines.CompletableDeferred

/** Hand-written [PlaceFinder]: [find] suspends, like a lookup over the network, until [respond] is called. */
class FakePlaceFinder : PlaceFinder {
    /** What was looked up, in call order. */
    val asked = mutableListOf<String>()

    private var pending: CompletableDeferred<PlaceAnswer>? = null

    override suspend fun find(text: String): PlaceAnswer {
        asked += text
        return CompletableDeferred<PlaceAnswer>().also { pending = it }.await()
    }

    fun respond(answer: PlaceAnswer) {
        pending?.complete(answer)
        pending = null
    }
}

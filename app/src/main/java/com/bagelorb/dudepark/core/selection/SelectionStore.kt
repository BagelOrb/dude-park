package com.bagelorb.dudepark.core.selection

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The selection and playhead the Map and the Timeline share. In memory: it survives switching between them, not an app restart. */
class SelectionStore {
    private val selected = MutableStateFlow<Selection?>(null)
    private val head = MutableStateFlow<Long?>(null)
    private val request = MutableStateFlow<Long?>(null)
    private val toMap = MutableStateFlow<MapRequest?>(null)
    val selection: StateFlow<Selection?> = selected.asStateFlow()
    val playhead: StateFlow<Long?> = head.asStateFlow()

    /** Set while the Timeline is asked to show the selection (or the playhead); it clears it once it has. */
    val timelineRequest: StateFlow<Long?> = request.asStateFlow()

    /** What the Map is asked to show; it clears a request once it has handled it. */
    val mapRequest: StateFlow<MapRequest?> = toMap.asStateFlow()

    fun requestMap(request: MapRequest) {
        toMap.value = request
    }

    /** Clears [request], unless a newer one has taken its place. */
    fun mapShown(request: MapRequest) {
        toMap.compareAndSet(request, null)
    }

    fun select(selection: Selection) {
        selected.value = selection
    }

    fun clear() {
        selected.value = null
    }

    fun movePlayhead(timeMillis: Long) {
        head.value = timeMillis
    }

    /** Asks the Timeline to show the middle of the selection, else the playhead. */
    fun requestTimeline() {
        request.value = selected.value?.let { (it.startMillis + it.endMillis) / 2 } ?: head.value
    }

    fun timelineShown() {
        request.value = null
    }
}

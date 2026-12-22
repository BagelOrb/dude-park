package com.bagelorb.dudepark.core.selection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class SelectionStoreRequestTest {
    private val store = SelectionStore()

    @Test
    fun showingTheMapIsAskedOnceAndCleared() {
        store.select(Selection(1, 2, SelectionKind.RANGE))
        val request = MapRequest.ShowSelection(store.selection.value, null)

        assertNull(store.mapRequest.value)
        store.requestMap(request)
        assertSame(request, store.mapRequest.value)
        store.mapShown(request)
        assertNull(store.mapRequest.value)
        assertEquals(Selection(1, 2, SelectionKind.RANGE), store.selection.value)
    }

    @Test
    fun anOldRequestDoesNotClearANewerEqualOne() {
        val old = MapRequest.ShowPlayhead(1)
        val newer = MapRequest.ShowPlayhead(1)
        store.requestMap(old)
        store.requestMap(newer)

        store.mapShown(old)

        assertSame(newer, store.mapRequest.value)
    }
}

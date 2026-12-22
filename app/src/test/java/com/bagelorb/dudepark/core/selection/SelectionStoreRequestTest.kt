package com.bagelorb.dudepark.core.selection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SelectionStoreRequestTest {
    @Test
    fun showingTheMapIsAskedOnceAndCleared() {
        val store = SelectionStore()
        store.select(Selection(1, 2, SelectionKind.RANGE))

        assertFalse(store.mapRequest.value)
        store.requestMap()
        assertEquals(true, store.mapRequest.value)
        store.mapShown()
        assertFalse(store.mapRequest.value)
        assertEquals(Selection(1, 2, SelectionKind.RANGE), store.selection.value)
    }
}

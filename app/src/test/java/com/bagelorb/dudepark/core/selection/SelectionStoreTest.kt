package com.bagelorb.dudepark.core.selection

import com.bagelorb.dudepark.core.testing.TestKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class SelectionStoreTest {
    private val store = SelectionStore()
    private val range = Selection(100, 300, SelectionKind.RANGE)

    @Test
    fun aSelectionAndAPlayheadAreKeptAndCleared() {
        store.select(range)
        store.movePlayhead(150)

        assertEquals(range, store.selection.value)
        assertEquals(150L, store.playhead.value)

        store.clear()

        assertNull(store.selection.value)
        assertEquals(150L, store.playhead.value)
    }

    @Test
    fun showingInTheTimelineAsksForTheMiddleOfTheSelectionElseThePlayhead() {
        store.movePlayhead(150)
        store.requestTimeline()
        assertEquals(150L, store.timelineRequest.value)

        store.select(range)
        store.requestTimeline()
        assertEquals(200L, store.timelineRequest.value)

        store.timelineShown()
        assertNull(store.timelineRequest.value)
    }
}

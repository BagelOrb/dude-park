package com.bagelorb.dudepark.feature.map

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Test

/** What the Map screen keeps across a rotation and a tab switch. */
class MapScreenStateTest {
    @Test
    fun theTappedParkingMarkAndTheFiltersSheetAreRestored() {
        val state = MapScreenState(TappedMark(3, logTag("an export")), showFilters = true)

        val saved = with(MapScreenState.Saver) { SaverScope { true }.save(state) }
        val restored = MapScreenState.Saver.restore(checkNotNull(saved))!!

        assertEquals(TappedMark(3, logTag("an export")), restored.tappedMark)
        assertEquals(true, restored.showFilters)
    }
}

package com.bagelorb.dudepark.feature.map

import androidx.compose.runtime.saveable.SaverScope
import com.bagelorb.dudepark.core.testing.TestKind
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

/** What the Map screen keeps across a rotation and a tab switch. */
@Category(TestKind.Logic::class)
class MapScreenStateTest {
    @Test
    fun theTappedParkingMarkAndPinAndTheFiltersSheetAreRestored() {
        val state = MapScreenState(TappedMark(3, logTag("an export")), showFilters = true, tappedPin = 8)

        val saved = with(MapScreenState.Saver) { SaverScope { true }.save(state) }
        val restored = MapScreenState.Saver.restore(checkNotNull(saved))!!

        assertEquals(TappedMark(3, logTag("an export")), restored.tappedMark)
        assertEquals(true, restored.showFilters)
        assertEquals(8L, restored.tappedPin)
    }
}

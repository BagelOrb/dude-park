package com.bagelorb.dudepark.feature.timeline

import com.bagelorb.dudepark.core.testing.TestKind
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

/** What is written in an event's block and where, with lines 14 px high and 4 px around the text. */
@Category(TestKind.Logic::class)
class EventTextTest {
    private fun text(blockPx: Float) = eventText("Vehicle", "14:02–14:40", blockPx, linePx = 14f, paddingPx = 4f)

    @Test
    fun aHighBlockHasTheTimesUnderTheName() {
        assertEquals(listOf("Vehicle", "14:02–14:40"), text(36f))
    }

    @Test
    fun aLowerBlockHasThemOnOneLine() {
        assertEquals(listOf("Vehicle, 14:02–14:40"), text(35f))
        assertEquals(listOf("Vehicle, 14:02–14:40"), text(14f))
    }

    @Test
    fun aBlockLowerThanALineHasNoText() {
        assertEquals(emptyList<String>(), text(13f))
    }

    @Test
    fun theTextIsAtTheTopOfItsBlock() {
        assertEquals(104f, eventTextTop(100f, 300f, textPx = 28f, paddingPx = 4f), 0.001f)
    }

    @Test
    fun whileTheTopOfALongEventIsScrolledAwayItsTextStaysOnScreen() {
        assertEquals(4f, eventTextTop(-500f, 300f, textPx = 28f, paddingPx = 4f), 0.001f)
    }

    @Test
    fun theTextLeavesTheScreenWithTheEndOfItsEvent() {
        assertEquals(-22f, eventTextTop(-500f, 10f, textPx = 28f, paddingPx = 4f), 0.001f)
    }

    @Test
    fun aLineInALowBlockIsCentred() {
        assertEquals(101f, eventTextTop(100f, 116f, textPx = 14f, paddingPx = 4f), 0.001f)
    }
}

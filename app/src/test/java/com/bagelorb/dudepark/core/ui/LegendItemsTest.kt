package com.bagelorb.dudepark.core.ui

import com.bagelorb.dudepark.core.model.ActivityClass
import org.junit.Assert.assertEquals
import org.junit.Test

class LegendItemsTest {
    @Test
    fun legendHasTheFourClassesInTieOrder() {
        assertEquals(listOf(ActivityClass.VEHICLE, ActivityClass.BICYCLE, ActivityClass.ON_FOOT, ActivityClass.STILL), legendClasses())
    }

    @Test
    fun theLineSampleIsAClassColour() {
        assertEquals("#257de0", ActivityColors.lineColor(LEGEND_LINE_CLASS, dark = false))
    }
}

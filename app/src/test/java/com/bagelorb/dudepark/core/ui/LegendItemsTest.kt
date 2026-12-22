package com.bagelorb.dudepark.core.ui

import com.bagelorb.dudepark.core.model.ActivityClass
import org.junit.Assert.assertEquals
import org.junit.Test

class LegendItemsTest {
    @Test
    fun legendHasTheFiveClassesInTieOrder() {
        assertEquals(
            listOf(ActivityClass.VEHICLE, ActivityClass.BICYCLE, ActivityClass.ON_FOOT, ActivityClass.STILL, ActivityClass.UNKNOWN),
            legendClasses(),
        )
    }

    @Test
    fun legendHasTheTwoLineStyles() {
        assertEquals(listOf(LegendLine.SOLID, LegendLine.DASHED), legendLines())
    }

    @Test
    fun solidSampleIsAClassBlueAndDashedSampleIsTheUnknownGrey() {
        assertEquals("#257de0", ActivityColors.lineColor(LegendLine.SOLID.sampleClass, dark = false))
        assertEquals("#8a8a8a", ActivityColors.lineColor(LegendLine.DASHED.sampleClass, dark = false))
    }
}

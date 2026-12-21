package com.bagelorb.dudepark.core.ui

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
    fun solidLineIsColouredAndDashedLineIsTheGreyOfUnknown() {
        assertEquals(ActivityClass.VEHICLE, LegendLine.SOLID.sampleClass)
        assertEquals(ActivityClass.UNKNOWN, LegendLine.DASHED.sampleClass)
        assertEquals(ActivityColors.lineColor(ActivityClass.UNKNOWN, dark = false), ActivityColors.lineColor(LegendLine.DASHED.sampleClass, dark = false))
    }
}

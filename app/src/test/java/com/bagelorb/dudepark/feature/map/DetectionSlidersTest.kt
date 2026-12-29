package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testSettingsSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class DetectionSlidersTest {
    private val sliders = detectionSliders(testSettingsSpec).associateBy { it.def.key }

    @Test
    fun everyDetectionSettingHasASliderAndOnlyTheSignificanceIsLogarithmic() {
        assertEquals(testSettingsSpec.defs.filter { it.group == "detection" }.map { it.key }, sliders.keys.toList())
        assertEquals(listOf("detection.significancePercent"), sliders.values.filter { it.logarithmic }.map { it.def.key })
    }

    @Test
    fun aLinearSliderMapsItsRangeEvenlyToIntegers() {
        val gap = sliders.getValue("detection.maxGapMinutes") // 1..60

        assertEquals(1, gap.value(0f))
        assertEquals(60, gap.value(1f))
        assertEquals(31, gap.value(0.5f))
        assertEquals(0.5f, gap.position(30.5), 1e-6f)
    }

    @Test
    fun theLogSliderPutsTheGeometricMiddleInTheMiddle() {
        val alpha = sliders.getValue("detection.significancePercent") // 0.1..20

        assertEquals(0.1, alpha.value(0f) as Double, 1e-9)
        assertEquals(20.0, alpha.value(1f) as Double, 1e-9)
        assertEquals(1.4, alpha.value(0.5f) as Double, 1e-9) // sqrt(2) = 1.414, two significant figures
        assertEquals(0.5f, alpha.position(Math.sqrt(2.0)), 1e-6f)
    }

    @Test
    fun positionsAndValuesAreClampedToTheRange() {
        sliders.values.forEach { slider ->
            assertEquals(0f, slider.position(-1000.0), 0f)
            assertEquals(1f, slider.position(1e9), 0f)
            assertEquals(slider.value(0f), slider.value(-2f))
            assertEquals(slider.value(1f), slider.value(3f))
            assertTrue(slider.def.check(slider.value(0.37f)) is com.bagelorb.dudepark.core.settings.CheckResult.Ok)
        }
    }
}

package com.bagelorb.dudepark.core.ui

import com.bagelorb.dudepark.core.model.ActivityClass
import org.junit.Assert.assertEquals
import org.junit.Test

class ActivityColorsTest {
    private fun hex(argb: Int) = "#%06x".format(argb and 0xFFFFFF)

    @Test
    fun classColoursArePinnedForLightAndDark() {
        val expected = listOf(
            Triple(ActivityClass.VEHICLE, "#257de0", "#338ced"),
            Triple(ActivityClass.ON_FOOT, "#f47230", "#e76624"),
            Triple(ActivityClass.BICYCLE, "#00b894", "#00a888"),
            Triple(ActivityClass.STILL, "#8a8a8a", "#9c9c9c"),
            Triple(ActivityClass.UNKNOWN, "#ffffff", "#ffffff"),
        )

        expected.forEach { (cls, light, dark) ->
            assertEquals("$cls light", light, hex(ActivityColors.fill(cls, dark = false)))
            assertEquals("$cls dark", dark, hex(ActivityColors.fill(cls, dark = true)))
        }
    }

    @Test
    fun colourFillsAreOpaque() {
        ActivityClass.entries.forEach {
            assertEquals(0xFF, ActivityColors.fill(it, dark = false) ushr 24)
            assertEquals(0xFF, ActivityColors.fill(it, dark = true) ushr 24)
        }
    }

    @Test
    fun theOutlineIsDarkInLightModeAndWhiteInDarkModeAtSeventyPercent() {
        assertEquals("#b31f1f1f", "#%08x".format(ActivityColors.outline(dark = false)))
        assertEquals("#b3ffffff", "#%08x".format(ActivityColors.outline(dark = true)))
    }

    @Test
    fun aColouredDotHasAOneDpOutlineAndAnUnknownDotAOnePointFiveDpGreyRing() {
        val vehicle = ActivityColors.dotStyle(ActivityClass.VEHICLE, dark = false)
        val unknown = ActivityColors.dotStyle(ActivityClass.UNKNOWN, dark = false)

        assertEquals(DotStyle("#257de0", "rgba(31,31,31,0.7)", 1f, surface = "#ffffff", surfaceWidth = 2f), vehicle)
        assertEquals(DotStyle("#ffffff", "#8a8a8a", 1.5f, surface = "#ffffff", surfaceWidth = 0f), unknown)
    }

    @Test
    fun unknownDotsKeepTheGreyRingInDarkMode() {
        assertEquals("#8a8a8a", ActivityColors.dotStyle(ActivityClass.UNKNOWN, dark = true).ring)
        assertEquals("#1c1b1f", ActivityColors.dotStyle(ActivityClass.VEHICLE, dark = true).surface)
        assertEquals("rgba(255,255,255,0.7)", ActivityColors.dotStyle(ActivityClass.STILL, dark = true).ring)
    }
}

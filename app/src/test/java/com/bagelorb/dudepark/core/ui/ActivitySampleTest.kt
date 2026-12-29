package com.bagelorb.dudepark.core.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.testing.ComposeHost
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.render
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** The sample of a class in a legend, at one pixel per dp. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Category(TestKind.Screen::class)
class ActivitySampleTest {
    @Test
    fun itIsADotOnALineBothInTheClassColour() {
        val host = ComposeHost { Box(Modifier.testTag("sample")) { ActivitySample(ActivityClass.VEHICLE, dark = false) } }
        val bounds = host.nodes().single { it.config.getOrNull(SemanticsProperties.TestTag) == "sample" }.boundsInWindow
        val pixels = render(host.view)
        val left = bounds.left.roundToInt()
        val right = bounds.right.roundToInt()
        val middleX = bounds.center.x.roundToInt()
        val middleY = bounds.center.y.roundToInt()

        val line = listOf(pixels.getPixel(left + 3, middleY), pixels.getPixel(right - 4, middleY))
        // Above the line's casing, still inside the dot.
        val dot = pixels.getPixel(middleX, middleY - 4)

        val blue = ActivityColors.fill(ActivityClass.VEHICLE, dark = false)
        assertEquals(listOf(blue, blue, blue), line + dot)
    }
}

package com.bagelorb.dudepark.feature.timeline

import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.testing.ComposeHost
import com.bagelorb.dudepark.core.testing.TestKind
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** The day above the agenda, laid out with real text widths. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Category(TestKind.Screen::class)
class DayHeaderTest {
    @Test
    fun theHoursOfAllFourClassesFitANarrowPhone() {
        val hours = hoursLine(ActivityClass.entries.associateWith { 1_800_000L })

        assertEquals("Vehicle 0.5 h · Bicycle 0.5 h · On foot 0.5 h · Still 0.5 h", hours.layoutInput.text.text)
        assertFalse(hours.isLineEllipsized(0))
    }

    @Test
    fun aDayWithoutActivitySaysSo() {
        assertEquals("No activity detected", hoursLine(emptyMap()).layoutInput.text.text)
    }

    private fun hoursLine(detected: Map<ActivityClass, Long>): TextLayoutResult {
        val day = DaySummary(LocalDate.of(2026, 3, 1), detected, distanceMeters = 0.0, stops = 0)
        // A phone 360 dp wide, less the margins.
        val host = ComposeHost { MaterialTheme { DayHeader(day, dark = false, Modifier.width(328.dp)) } }
        return host.nodes().mapNotNull { node ->
            val results = mutableListOf<TextLayoutResult>()
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
            results.singleOrNull()
        }.last()
    }
}

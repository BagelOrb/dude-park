package com.bagelorb.dudepark.feature.timeline

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.testing.ComposeHost
import java.time.Duration
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The lines of the card at the cursor. */
@RunWith(RobolectricTestRunner::class)
class CursorCardTest {
    @Test
    fun withoutAnEstimateThatSaysSomethingThereIsNoGoogleLine() {
        // An estimate of only Tilting and Unknown has no bar, so there is none at the cursor.
        val data = TimelineData(emptyList(), emptyList(), oldestMillis = 0, estimateMaxAge = Duration.ofMinutes(10))
        val state = TimelineUiState(TimeFilter.All, data, TimelineViewport(3_600_000, 3_600_000), activityPermissionGranted = true)

        val host = ComposeHost { MaterialTheme { Readout(state, data, timeMillis = 60_000) } }

        val lines = host.nodes().flatMap { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } }
        assertTrue(lines.toString(), lines.any { it.startsWith("Detected") } && lines.none { it.startsWith("Google") })
    }
}

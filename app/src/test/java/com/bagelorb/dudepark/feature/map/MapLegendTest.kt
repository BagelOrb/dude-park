package com.bagelorb.dudepark.feature.map

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.bagelorb.dudepark.core.testing.ComposeHost
import com.bagelorb.dudepark.core.testing.TestKind
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What the expanded legend on the map says. */
@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Screen::class)
class MapLegendTest {
    @Test
    fun theExpandedLegendHasOneRowPerClassAndNoneForLineStyles() {
        val host = ComposeHost { MaterialTheme { MapLegend(expanded = true, onToggle = {}) } }

        val rows = host.nodes().flatMap { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } }

        assertEquals(listOf("Vehicle", "Bicycle", "On foot", "Still"), rows)
    }
}

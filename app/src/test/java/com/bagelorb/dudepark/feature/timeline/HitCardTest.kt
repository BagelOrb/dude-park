package com.bagelorb.dudepark.feature.timeline

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.testing.ComposeHost
import com.bagelorb.dudepark.domain.classification.ActivityPeriod
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The first lines of the card of a tap. */
@RunWith(RobolectricTestRunner::class)
class HitCardTest {
    private val event = ActivityPeriod(startMillis = 0, endMillis = 3_600_000, ActivityClass.BICYCLE)

    @Test
    fun aTapOnAnEventNamesItAndDoesNotSayThereIsNoData() {
        val lines = lines(TimelineHit(1_800_000, estimate = null, mark = null, event))

        assertEquals("Bicycle", lines.first())
        assertEquals(false, "No data" in lines)
    }

    @Test
    fun aTapThatFoundNothingSaysSo() {
        assertEquals(true, "No data" in lines(TimelineHit(1_800_000, estimate = null, mark = null, event = null)))
    }

    private fun lines(hit: TimelineHit): List<String> {
        val host = ComposeHost { MaterialTheme { HitCard(hit, onShowOnMap = { _, _ -> }, onSelect = {}) } }
        return host.nodes().flatMap { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } }
    }
}

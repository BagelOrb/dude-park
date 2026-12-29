package com.bagelorb.dudepark.feature.timeline

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.testing.ComposeHost
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.domain.classification.ActivityPeriod
import com.bagelorb.dudepark.domain.classification.PeriodEdits
import com.bagelorb.dudepark.domain.detection.TrackPoint
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The first lines of the card of a tap. */
@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Screen::class)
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

    @Test
    fun onALowScreenTheButtonsKeepTheirHeight() {
        val confidences = mapOf(
            ActivityType.IN_VEHICLE to 40, ActivityType.ON_BICYCLE to 30, ActivityType.WALKING to 20, ActivityType.STILL to 10,
        )
        val start = Instant.EPOCH
        val stop = TrackPoint.Stationary(52.0, 5.0, start, start.plusSeconds(3600), 10, 8f)
        val hit = TimelineHit(1_800_000, ActivityEstimate(start, confidences), TrackMark(stop, 0, 3_600_000, ActivityClass.BICYCLE), event)

        val host = ComposeHost {
            MaterialTheme { HitCard(hit, onShowOnMap = { _, _ -> }, onSelect = {}, Modifier.width(344.dp).heightIn(max = 240.dp)) }
        }

        val heights = listOf("Show on map", "Select").map { name ->
            host.nodes().single { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == name } }.size.height
        }
        assertTrue(heights.toString(), heights.all { it > 0 })
    }

    @Test
    fun theCardNamesWhatCanBeMergedIntoWhat() {
        val hit = TimelineHit(1_800_000, estimate = null, mark = null, event)
        val merged = mutableListOf<Pair<ActivityPeriod, ActivityClass>>()
        val host = ComposeHost {
            MaterialTheme {
                HitCard(
                    hit, onShowOnMap = { _, _ -> }, onSelect = {}, edits = PeriodEdits(event, listOf(ActivityClass.VEHICLE), isMerged = true),
                    onMerge = { period, into -> merged += period to into },
                )
            }
        }
        val buttons = host.nodes().filter { SemanticsActions.OnClick in it.config }
        fun textOf(node: SemanticsNode): String = node.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString { it.text } +
            node.children.joinToString("", transform = ::textOf)

        val merge = buttons.single { textOf(it).startsWith("Merge Bicycle ") && textOf(it).endsWith(" into Vehicle") }
        assertEquals(1, buttons.count { textOf(it).startsWith("Undo merges in Bicycle ") })

        merge.config[SemanticsActions.OnClick].action?.invoke()

        assertEquals(listOf(event to ActivityClass.VEHICLE), merged)
    }
    private fun lines(hit: TimelineHit): List<String> {
        val host = ComposeHost { MaterialTheme { HitCard(hit, onShowOnMap = { _, _ -> }, onSelect = {}) } }
        return host.nodes().flatMap { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } }
    }
}

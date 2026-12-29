package com.bagelorb.dudepark.feature.map.maplibre

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.feature.map.features
import com.bagelorb.dudepark.feature.map.loc
import com.bagelorb.dudepark.feature.map.rangeSelection
import com.bagelorb.dudepark.feature.map.stop
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.float
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.maplibre.geojson.Feature
import org.robolectric.RobolectricTestRunner

/** What the dashboard adds to the map's style: the dimming expression, run on the map's own features, and the disc sizes. */
@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Android::class)
class MapLibreAdapterDashboardTest {
    // A stop 0–100 s, a piece to 200, a loc at 200, a piece to 300, a loc at 300.
    private val drawn = features(listOf(stop(1_000, 1_100), loc(1_200, 52.01), loc(1_300, 52.02)), ActivityClass.VEHICLE, ActivityClass.ON_FOOT)
    private val dots = MapLibreAdapter.dots(drawn).features().orEmpty()
    private val pieces = MapLibreAdapter.line(drawn).features().orEmpty()

    private fun opacities(features: List<Feature>, from: Long?, to: Long?, dot: Boolean): List<Float> {
        val selection = if (from == null || to == null) null else rangeSelection(from * 1000, to * 1000)
        val expression = Json.parseToJsonElement(MapLibreAdapter.selectionOpacity(drawn, selection, dot).toString())
        return features.map { (evaluate(expression, it) as JsonPrimitive).float }
    }

    /** The few operators the expression uses. */
    private fun evaluate(node: JsonElement, feature: Feature): JsonElement {
        if (node !is JsonArray) return node
        fun number(i: Int) = (evaluate(node[i], feature) as JsonPrimitive).float
        fun truth(e: JsonElement) = (e as JsonPrimitive).booleanOrNull!!
        return when (val operator = (node[0] as JsonPrimitive).content) {
            "get" -> JsonPrimitive(feature.getNumberProperty((node[1] as JsonPrimitive).content).toFloat())
            "case" -> evaluate(node[if (truth(evaluate(node[1], feature))) 2 else 3], feature)
            "all" -> JsonPrimitive(node.drop(1).all { truth(evaluate(it, feature)) })
            "<=" -> JsonPrimitive(number(1) <= number(2))
            ">=" -> JsonPrimitive(number(1) >= number(2))
            "<" -> JsonPrimitive(number(1) < number(2))
            ">" -> JsonPrimitive(number(1) > number(2))
            else -> error("unexpected operator $operator")
        }
    }

    @Test
    fun withoutASelectionNothingIsDimmed() {
        assertEquals(listOf(1f, 1f, 1f), opacities(dots, null, null, dot = true))
        assertEquals(listOf(1f, 1f), opacities(pieces, null, null, dot = false))
    }

    @Test
    fun aDotIsInsideWhenItsTimeTouchesTheSelection() {
        assertEquals(listOf(1f, 1f, 0.25f), opacities(dots, 1_050, 1_200, dot = true)) // a stop that began before it counts
        assertEquals(listOf(0.25f, 1f, 1f), opacities(dots, 1_200, 1_300, dot = true))
    }

    @Test
    fun aLinePieceIsInsideOnlyWhenItSharesTimeWithTheSelection() {
        assertEquals(listOf(1f, 0.25f), opacities(pieces, 1_100, 1_200, dot = false)) // the second only touches
        assertEquals(listOf(0.25f, 1f), opacities(pieces, 1_200, 1_300, dot = false))
    }

    @Test
    fun aDiscForASelectionInsideAStopShowsAroundTheStopsDot() {
        val halo = dots.first().getNumberProperty("haloRadius").toFloat()

        assertTrue(MapLibreAdapter.SELECTION_DISC_RADIUS > halo + 3)
    }
}

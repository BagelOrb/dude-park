package com.bagelorb.dudepark.feature.map.maplibre

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.feature.map.CameraTarget
import com.bagelorb.dudepark.feature.map.GeoPoint
import com.bagelorb.dudepark.feature.map.LinePiece
import com.bagelorb.dudepark.feature.map.MapFeatures
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The line source and layer filters of [MapLibreAdapter]; the native layers themselves are checked on a phone. */
@RunWith(RobolectricTestRunner::class)
class MapLibreAdapterLineTest {
    private fun featuresOf(vararg classes: ActivityClass) = MapFeatures(
        points = emptyList(),
        line = classes.mapIndexed { i, c -> LinePiece(GeoPoint(i.toDouble(), 5.0), GeoPoint(i + 1.0, 5.0), c) },
        camera = CameraTarget.Default,
    )

    private val pieces get() = MapLibreAdapter.line(featuresOf(ActivityClass.VEHICLE, ActivityClass.UNKNOWN, ActivityClass.STILL)).features().orEmpty()

    @Test
    fun theLineHasOneFeatureForEachPiece() {
        assertEquals(3, pieces.size)
    }

    @Test
    fun eachFeatureIsAStraightPieceBetweenItsTwoPoints() {
        val coordinates = pieces[1].geometry().let { it as org.maplibre.geojson.LineString }.coordinates().map { it.latitude() to it.longitude() }

        assertEquals(listOf(1.0 to 5.0, 2.0 to 5.0), coordinates)
    }

    @Test
    fun eachFeatureCarriesItsClassAndTheLightPaletteColourOfThatClass() {
        assertEquals(
            listOf("VEHICLE" to "#257de0", "UNKNOWN" to "#8a8a8a", "STILL" to "#8a8a8a"),
            pieces.map { it.getStringProperty("class") to it.getStringProperty("color") },
        )
    }

    @Test
    fun noPiecesGiveAnEmptyCollection() {
        assertEquals(0, MapLibreAdapter.line(featuresOf()).features().orEmpty().size)
    }

    @Test
    fun onlyUnknownPiecesPassTheDashedFilter() {
        assertEquals("""["==",["get","class"],"UNKNOWN"]""", MapLibreAdapter.DASHED_FILTER.toString().replace(" ", ""))
    }

    @Test
    fun everyPieceButUnknownPassesTheSolidFilter() {
        assertEquals("""["!=",["get","class"],"UNKNOWN"]""", MapLibreAdapter.SOLID_FILTER.toString().replace(" ", ""))
    }
}

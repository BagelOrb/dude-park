package com.bagelorb.dudepark.feature.map.maplibre

import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.ui.PinColor
import com.bagelorb.dudepark.core.ui.PinIcon
import com.bagelorb.dudepark.core.ui.PinLook
import com.bagelorb.dudepark.feature.map.GeoPoint
import com.bagelorb.dudepark.feature.map.spots.SpotMarker
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Polygon

@Category(TestKind.Logic::class)
class SpotLayerTest {
    @Test
    fun theWayOfATripIsALineAndOnePlaceIsNone() {
        val way = listOf(GeoPoint(52.0, 5.0), GeoPoint(52.1, 5.2))

        val line = SpotLayer.wayFeatures(way).features()!!.single().geometry() as LineString

        assertEquals(listOf(5.0 to 52.0, 5.2 to 52.1), line.coordinates().map { it.longitude() to it.latitude() })
        assertEquals(0, SpotLayer.wayFeatures(way.take(1)).features()!!.size)
    }

    @Test
    fun eachMarkerNamesItsImageAndItsPlaceInTheListAndALeftSpotIsFaded() {
        val car = PinLook(PinIcon.CAR, PinColor.BLUE)
        val markers = listOf(
            SpotMarker.Numbered(GeoPoint(52.1, 5.0), 10f, number = 1),
            SpotMarker.Pin(GeoPoint(52.0, 5.0), 10f, car, isFaded = true),
            SpotMarker.Pin(GeoPoint(52.2, 5.0), 10f, car, isFaded = false),
        )

        val features = SpotLayer.features(markers).features()!!

        assertEquals(listOf(0, 1, 2), features.map { it.getNumberProperty(SpotLayer.INDEX_PROPERTY).toInt() })
        assertEquals(
            listOf("dudepark-spot-1", ParkPinLayer.imageName(car), ParkPinLayer.imageName(car)),
            features.map { it.getStringProperty(SpotLayer.IMAGE_PROPERTY) },
        )
        assertEquals(listOf(1f, 0.5f, 1f), features.map { it.getNumberProperty(SpotLayer.OPACITY_PROPERTY).toFloat() })
    }

    @Test
    fun eachMarkerHasACircleAsWideAsItIsInaccurateUnlessTheRingIsThere() {
        val car = PinLook(PinIcon.CAR, PinColor.BLUE)
        val markers = listOf(SpotMarker.Pin(GeoPoint(52.0, 5.0), null, car), SpotMarker.Numbered(GeoPoint(52.0, 5.0), 111.195f, number = 1))

        val circle = SpotLayer.circles(markers).features()!!.single().geometry() as Polygon

        // One thousandth of a degree of latitude is 111.195 m.
        assertEquals(52.001, circle.coordinates().single().maxOf { it.latitude() }, 1e-6)
    }
}

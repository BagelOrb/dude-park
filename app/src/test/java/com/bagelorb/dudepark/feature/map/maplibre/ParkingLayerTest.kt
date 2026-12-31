package com.bagelorb.dudepark.feature.map.maplibre

import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.ui.PinColor
import com.bagelorb.dudepark.core.ui.PinIcon
import com.bagelorb.dudepark.core.ui.PinLook
import com.bagelorb.dudepark.feature.map.GeoPoint
import com.bagelorb.dudepark.feature.map.parkings.PinMarker
import com.bagelorb.dudepark.feature.map.parkings.TripLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Polygon

@Category(TestKind.Logic::class)
class ParkingLayerTest {
    @Test
    fun theWayOfATripIsALineAndOnePlaceIsNone() {
        val way = listOf(GeoPoint(52.0, 5.0), GeoPoint(52.1, 5.2))

        val line = ParkingLayer.wayFeatures(way).features()!!.single().geometry() as LineString

        assertEquals(listOf(5.0 to 52.0, 5.2 to 52.1), line.coordinates().map { it.longitude() to it.latitude() })
        assertEquals(0, ParkingLayer.wayFeatures(way.take(1)).features()!!.size)
    }

    @Test
    fun eachTripIsALineOrADotInItsColourAndTheSelectedOneStandsOut() {
        val way = listOf(GeoPoint(52.0, 5.0), GeoPoint(52.1, 5.2))
        val trips = listOf(
            TripLine(way, 0xFFD32F2F.toInt(), TripLine.Emphasis.FADED), TripLine(emptyList(), 0, TripLine.Emphasis.NORMAL),
            TripLine(way.take(1), 0xFF00B894.toInt(), TripLine.Emphasis.SELECTED),
        )

        val (line, dot) = ParkingLayer.tripFeatures(trips).features()!!

        assertEquals(listOf("LineString", "Point"), listOf(line, dot).map { it.geometry()!!.type() })
        assertEquals("their place in the list", listOf(0, 2), listOf(line, dot).map { it.getNumberProperty(ParkingLayer.INDEX_PROPERTY).toInt() })
        assertEquals("#d32f2f", line.getStringProperty(ParkingLayer.COLOR_PROPERTY))
        fun value(name: String) = listOf(line, dot).map { it.getNumberProperty(name).toFloat() }
        assertTrue(value(ParkingLayer.OPACITY_PROPERTY).let { it[0] < it[1] } && value(ParkingLayer.WIDTH_PROPERTY).let { it[0] < it[1] })
    }

    @Test
    fun eachMarkerNamesItsImageAndItsPlaceInTheListAndALeftParkingIsFaded() {
        val car = PinLook(PinIcon.CAR, PinColor.BLUE)
        val markers = listOf(
            PinMarker.Numbered(GeoPoint(52.1, 5.0), 10f, number = 1),
            PinMarker.Pin(GeoPoint(52.0, 5.0), 10f, car, isFaded = true),
            PinMarker.Pin(GeoPoint(52.2, 5.0), 10f, car, isFaded = false),
        )

        val features = ParkingLayer.features(markers).features()!!

        assertEquals(listOf(0, 1, 2), features.map { it.getNumberProperty(ParkingLayer.INDEX_PROPERTY).toInt() })
        assertEquals(
            listOf("dudepark-parking-1", ParkPinLayer.imageName(car), ParkPinLayer.imageName(car)),
            features.map { it.getStringProperty(ParkingLayer.IMAGE_PROPERTY) },
        )
        assertEquals(listOf(1f, 0.5f, 1f), features.map { it.getNumberProperty(ParkingLayer.OPACITY_PROPERTY).toFloat() })
    }

    @Test
    fun eachMarkerHasACircleAsWideAsItIsInaccurateUnlessTheRingIsThere() {
        val car = PinLook(PinIcon.CAR, PinColor.BLUE)
        val markers = listOf(PinMarker.Pin(GeoPoint(52.0, 5.0), null, car), PinMarker.Numbered(GeoPoint(52.0, 5.0), 111.195f, number = 1))

        val circle = ParkingLayer.circles(markers).features()!!.single().geometry() as Polygon

        // One thousandth of a degree of latitude is 111.195 m.
        assertEquals(52.001, circle.coordinates().single().maxOf { it.latitude() }, 1e-6)
    }
}

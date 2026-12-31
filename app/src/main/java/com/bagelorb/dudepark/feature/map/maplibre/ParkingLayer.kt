package com.bagelorb.dudepark.feature.map.maplibre

import android.content.Context
import android.graphics.Color
import androidx.core.graphics.toColorInt
import com.bagelorb.dudepark.feature.map.GeoPoint
import com.bagelorb.dudepark.feature.map.parkings.PinMarker
import com.bagelorb.dudepark.feature.map.parkings.TripLine
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleOpacity
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeOpacity
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.iconAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.iconAnchor
import org.maplibre.android.style.layers.PropertyFactory.iconIgnorePlacement
import org.maplibre.android.style.layers.PropertyFactory.iconImage
import org.maplibre.android.style.layers.PropertyFactory.iconOpacity
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineOpacity
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

/**
 * The parkings on their own map: the pins that answer, the numbered other possibilities, how accurate each is,
 * the place the phone was last at and the way of a trip.
 */
internal object ParkingLayer {
    const val LAYER = "dudepark-parkings"

    /** The marker's place in the list that was drawn. */
    const val INDEX_PROPERTY = "index"
    const val IMAGE_PROPERTY = "image"
    const val OPACITY_PROPERTY = "opacity"
    private const val SOURCE = "dudepark-parkings-source"
    private const val CIRCLES_SOURCE = "dudepark-parking-circles-source"
    private const val CIRCLES_LAYER = "dudepark-parking-circles"
    private const val ME_SOURCE = "dudepark-me-source"
    private const val ME_LAYER = "dudepark-me"
    const val TRIPS_LAYER = "dudepark-trips"
    const val STOPS_LAYER = "dudepark-stops"
    const val COLOR_PROPERTY = "color"
    const val WIDTH_PROPERTY = "width"
    private const val TRIPS_SOURCE = "dudepark-trips-source"
    private const val WAY_SOURCE = "dudepark-way-source"
    private const val WAY_LAYER = "dudepark-way"
    private const val ME_COLOR = "#1a73e8"
    private const val FADED_OPACITY = 0.5f
    private const val FADED_TRIP_OPACITY = 0.3f

    /** Darker than the map and no colour of a pin: a possibility, not an answer. */
    private const val NUMBER_COLOR = 0xFF5F6368.toInt()

    fun add(style: Style) {
        style.addSource(GeoJsonSource(CIRCLES_SOURCE))
        style.addSource(GeoJsonSource(TRIPS_SOURCE))
        style.addSource(GeoJsonSource(WAY_SOURCE))
        style.addSource(GeoJsonSource(ME_SOURCE))
        style.addSource(GeoJsonSource(SOURCE))
        style.addLayer(AccuracyCircles.layer(CIRCLES_LAYER, CIRCLES_SOURCE))
        style.addLayer(
            LineLayer(WAY_LAYER, WAY_SOURCE).withProperties(
                lineColor(ME_COLOR.toColorInt()), lineWidth(5f), lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND),
            ),
        )
        addTrips(style)
        style.addLayer(
            CircleLayer(ME_LAYER, ME_SOURCE).withProperties(
                circleRadius(7f), circleColor(ME_COLOR.toColorInt()), circleStrokeColor(Color.WHITE), circleStrokeWidth(3f),
            ),
        )
        style.addLayer(
            SymbolLayer(LAYER, SOURCE).withProperties(
                iconImage(Expression.get(IMAGE_PROPERTY)), iconOpacity(Expression.get(OPACITY_PROPERTY)),
                iconAnchor(Property.ICON_ANCHOR_BOTTOM), iconAllowOverlap(true), iconIgnorePlacement(true),
            ),
        )
    }

    /** A line for a trip, and a dot for where one stood still. */
    private fun addTrips(style: Style) {
        val color = Expression.toColor(Expression.get(COLOR_PROPERTY))
        val opacity = Expression.get(OPACITY_PROPERTY)
        style.addLayer(
            LineLayer(TRIPS_LAYER, TRIPS_SOURCE).withProperties(
                lineColor(color), lineOpacity(opacity), lineWidth(Expression.get(WIDTH_PROPERTY)),
                lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND),
            ),
        )
        style.addLayer(
            CircleLayer(STOPS_LAYER, TRIPS_SOURCE).withProperties(
                circleRadius(6f), circleColor(color), circleOpacity(opacity), circleStrokeOpacity(opacity),
                circleStrokeColor(Color.WHITE), circleStrokeWidth(2f),
            ).withFilter(Expression.eq(Expression.geometryType(), Expression.literal("Point"))),
        )
    }

    fun updateTrips(style: Style, trips: List<TripLine>) {
        style.getSourceAs<GeoJsonSource>(TRIPS_SOURCE)?.setGeoJson(tripFeatures(trips))
    }

    /** The later in the list, the higher on the map. */
    fun tripFeatures(trips: List<TripLine>): FeatureCollection = FeatureCollection.fromFeatures(
        trips.mapIndexedNotNull { index, trip ->
            val points = trip.way.map { Point.fromLngLat(it.longitude, it.latitude) }
            val shape = if (points.size > 1) LineString.fromLngLats(points) else points.firstOrNull() ?: return@mapIndexedNotNull null
            Feature.fromGeometry(shape).also {
                it.addNumberProperty(INDEX_PROPERTY, index)
                it.addStringProperty(COLOR_PROPERTY, "#%06x".format(trip.color and 0xFFFFFF))
                it.addNumberProperty(OPACITY_PROPERTY, if (trip.emphasis == TripLine.Emphasis.FADED) FADED_TRIP_OPACITY else 1f)
                it.addNumberProperty(WIDTH_PROPERTY, if (trip.emphasis == TripLine.Emphasis.SELECTED) 7f else 4f)
            }
        },
    )

    fun update(style: Style, context: Context, markers: List<PinMarker>) {
        // Images first: a marker that names a missing one isn't drawn.
        markers.forEach { marker ->
            val name = imageName(marker)
            if (style.getImage(name) == null) style.addImage(name, image(context, marker))
        }
        style.getSourceAs<GeoJsonSource>(SOURCE)?.setGeoJson(features(markers))
        style.getSourceAs<GeoJsonSource>(CIRCLES_SOURCE)?.setGeoJson(circles(markers))
    }

    /** How accurate each of the [markers] is, where it has that. */
    fun circles(markers: List<PinMarker>): FeatureCollection =
        AccuracyCircles.around(markers.mapNotNull { marker -> marker.accuracyMeters?.let { marker.position to it } })

    /** Draws the way of a trip; none when [way] is empty. */
    fun updateWay(style: Style, way: List<GeoPoint>) {
        style.getSourceAs<GeoJsonSource>(WAY_SOURCE)?.setGeoJson(wayFeatures(way))
    }

    fun wayFeatures(way: List<GeoPoint>): FeatureCollection {
        val line = way.map { Point.fromLngLat(it.longitude, it.latitude) }.takeIf { it.size > 1 }?.let(LineString::fromLngLats)
        return FeatureCollection.fromFeatures(listOfNotNull(line?.let { Feature.fromGeometry(it) }))
    }

    fun updateMe(style: Style, me: GeoPoint?) {
        val features = listOfNotNull(me?.let { Feature.fromGeometry(Point.fromLngLat(it.longitude, it.latitude)) })
        style.getSourceAs<GeoJsonSource>(ME_SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(features))
    }

    fun features(markers: List<PinMarker>): FeatureCollection = FeatureCollection.fromFeatures(
        markers.mapIndexed { index, marker ->
            Feature.fromGeometry(Point.fromLngLat(marker.position.longitude, marker.position.latitude)).also {
                it.addNumberProperty(INDEX_PROPERTY, index)
                it.addStringProperty(IMAGE_PROPERTY, imageName(marker))
                val isFaded = marker is PinMarker.Pin && marker.isFaded
                it.addNumberProperty(OPACITY_PROPERTY, if (isFaded) FADED_OPACITY else 1f)
            }
        },
    )

    private fun imageName(marker: PinMarker): String = when (marker) {
        is PinMarker.Pin -> ParkPinLayer.imageName(marker.look)
        is PinMarker.Numbered -> "dudepark-parking-${marker.number}"
    }

    private fun image(context: Context, marker: PinMarker) = when (marker) {
        is PinMarker.Pin -> ParkPinLayer.image(context, marker.look)
        is PinMarker.Numbered -> ParkPinLayer.numberImage(context, marker.number, NUMBER_COLOR)
    }
}

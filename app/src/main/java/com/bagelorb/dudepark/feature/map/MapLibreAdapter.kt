package com.bagelorb.dudepark.feature.map

import android.graphics.Color
import org.maplibre.android.camera.CameraUpdate
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory.fillColor
import org.maplibre.android.style.layers.PropertyFactory.fillOpacity
import org.maplibre.android.style.layers.PropertyFactory.fillOutlineColor
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon

/** Converts [MapFeatures] to MapLibre types and manages the sources and layers they live in. Not unit-tested: needs the native map. */
internal object MapLibreAdapter {
    const val STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"
    const val DOTS_LAYER = "fix-dots"
    private const val DOTS_SOURCE = "fix-dots-source"
    private const val LINE_SOURCE = "fix-line-source"
    private const val LINE_LAYER = "fix-line"
    private const val CIRCLES_SOURCE = "fix-circles-source"
    private const val CIRCLES_LAYER = "fix-circles"
    private const val DOT_COLOR = "#E53935"

    /** Feature property holding the position of the fix in [MapFeatures.points]. */
    const val INDEX_PROPERTY = "index"
    private const val TIME_PROPERTY = "time"
    private const val ACCURACY_PROPERTY = "accuracy"

    /** Zoom for a camera on one place, and for the empty map (the Netherlands). */
    private const val SINGLE_POINT_ZOOM = 16.0
    private const val DEFAULT_ZOOM = 6.0
    private val DEFAULT_CENTER = LatLng(52.1, 5.3)
    private const val FIT_PADDING_PX = 120

    /** Adds the (empty) sources and the line and dot layers to a freshly loaded [style]. */
    fun addLayers(style: Style) {
        style.addSource(GeoJsonSource(CIRCLES_SOURCE))
        style.addSource(GeoJsonSource(LINE_SOURCE))
        style.addSource(GeoJsonSource(DOTS_SOURCE))
        // Accuracy circles go below the line and the dots: dot colour at ~15 % opacity with a thin outline.
        style.addLayer(
            FillLayer(CIRCLES_LAYER, CIRCLES_SOURCE).withProperties(
                fillColor(Color.parseColor(DOT_COLOR)),
                fillOpacity(0.15f),
                fillOutlineColor(Color.parseColor(DOT_COLOR)),
            ),
        )
        style.addLayer(LineLayer(LINE_LAYER, LINE_SOURCE).withProperties(lineColor(Color.parseColor("#1565C0")), lineWidth(3f)))
        style.addLayer(
            CircleLayer(DOTS_LAYER, DOTS_SOURCE).withProperties(
                circleRadius(6f),
                circleColor(Color.parseColor(DOT_COLOR)),
                circleStrokeColor(Color.WHITE),
                circleStrokeWidth(1.5f),
            ),
        )
    }

    /** Replaces the data of the existing sources; layers are not recreated. */
    fun update(style: Style, features: MapFeatures) {
        style.getSourceAs<GeoJsonSource>(DOTS_SOURCE)?.setGeoJson(dots(features))
        style.getSourceAs<GeoJsonSource>(LINE_SOURCE)?.setGeoJson(line(features))
        style.getSourceAs<GeoJsonSource>(CIRCLES_SOURCE)?.setGeoJson(circles(features))
    }

    fun dots(features: MapFeatures): FeatureCollection = FeatureCollection.fromFeatures(
        features.points.mapIndexed { index, point ->
            Feature.fromGeometry(Point.fromLngLat(point.position.longitude, point.position.latitude)).also { feature ->
                feature.addNumberProperty(INDEX_PROPERTY, index)
                feature.addNumberProperty(TIME_PROPERTY, point.time.toEpochMilli())
                point.accuracyMeters?.let { feature.addNumberProperty(ACCURACY_PROPERTY, it) }
            }
        },
    )

    fun circles(features: MapFeatures): FeatureCollection = FeatureCollection.fromFeatures(
        features.circles.map { ring ->
            Feature.fromGeometry(Polygon.fromLngLats(listOf(ring.map { Point.fromLngLat(it.longitude, it.latitude) })))
        },
    )

    fun line(features: MapFeatures): FeatureCollection = FeatureCollection.fromFeatures(
        if (features.line.size < 2) {
            emptyList()
        } else {
            listOf(Feature.fromGeometry(LineString.fromLngLats(features.line.map { Point.fromLngLat(it.longitude, it.latitude) })))
        },
    )

    /** The camera move for [target]. */
    fun cameraUpdate(target: CameraTarget): CameraUpdate = when (target) {
        CameraTarget.Default -> CameraUpdateFactory.newLatLngZoom(DEFAULT_CENTER, DEFAULT_ZOOM)
        is CameraTarget.Single ->
            CameraUpdateFactory.newLatLngZoom(LatLng(target.point.latitude, target.point.longitude), SINGLE_POINT_ZOOM)
        is CameraTarget.Fit -> CameraUpdateFactory.newLatLngBounds(
            LatLngBounds.from(target.north, target.east, target.south, target.west),
            FIT_PADDING_PX,
        )
    }
}

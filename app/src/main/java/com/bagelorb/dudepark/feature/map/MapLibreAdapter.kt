package com.bagelorb.dudepark.feature.map

import android.graphics.Color
import com.bagelorb.dudepark.core.ui.ActivityClass
import com.bagelorb.dudepark.core.ui.ActivityColors
import org.maplibre.android.camera.CameraUpdate
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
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
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineDasharray
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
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
    private const val HALO_LAYER = "fix-dots-halo"
    private const val DOTS_SOURCE = "fix-dots-source"
    private const val LINE_SOURCE = "fix-line-source"
    private const val LINE_CASING_LAYER = "fix-line-casing"
    private const val LINE_DASHED_CASING_LAYER = "fix-line-dashed-casing"
    private const val LINE_LAYER = "fix-line"
    private const val LINE_DASHED_LAYER = "fix-line-dashed"
    private const val CLASS_PROPERTY = "class"
    private const val COLOR_PROPERTY = "color"
    private const val LINE_WIDTH = 3f
    private const val CASING_WIDTH = 5f
    /** MapLibre measures a dash pattern in line widths: 2 × 3 = 6 on, 6 off for the line, and the same lengths for the 5-wide casing. */
    private val LINE_DASH = arrayOf(2f, 2f)
    private val CASING_DASH = arrayOf(1.2f, 1.2f)
    private const val CIRCLES_SOURCE = "fix-circles-source"
    private const val CIRCLES_LAYER = "fix-circles"
    /** The accuracy circles stay neutral: colour means only activity. */
    private const val NEUTRAL_COLOR = "#757575"

    /** Which features the solid and the dashed (Unknown) line layers draw: the dash pattern is not data-driven in MapLibre, so two layers split on the class. */
    val SOLID_FILTER: Expression = Expression.neq(Expression.get(CLASS_PROPERTY), Expression.literal(ActivityClass.UNKNOWN.name))
    val DASHED_FILTER: Expression = Expression.eq(Expression.get(CLASS_PROPERTY), Expression.literal(ActivityClass.UNKNOWN.name))

    /** Feature property holding the position of the fix in [MapFeatures.points]. */
    const val INDEX_PROPERTY = "index"
    private const val TIME_PROPERTY = "time"
    private const val ACCURACY_PROPERTY = "accuracy"
    private const val RADIUS_PROPERTY = "radius"
    private const val FILL_PROPERTY = "fill"
    private const val RING_PROPERTY = "ring"
    private const val RING_WIDTH_PROPERTY = "ringWidth"
    private const val HALO_RADIUS_PROPERTY = "haloRadius"
    private const val SURFACE_PROPERTY = "surface"
    private const val FIX_RADIUS = 6f
    private const val STATIONARY_RADIUS = 10f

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
        // Accuracy circles go below the line and the dots: neutral at ~15 % opacity with a thin outline.
        style.addLayer(
            FillLayer(CIRCLES_LAYER, CIRCLES_SOURCE).withProperties(
                fillColor(Color.parseColor(NEUTRAL_COLOR)),
                fillOpacity(0.15f),
                fillOutlineColor(Color.parseColor(NEUTRAL_COLOR)),
            ),
        )
        addLineLayers(style)
        // The surface ring is a bigger disc below the dots (MapLibre centres a stroke on the radius, so the disc reaches radius + ringWidth / 2 + surfaceWidth); the dot has its relief outline (or the Unknown grey ring) as stroke.
        style.addLayer(
            CircleLayer(HALO_LAYER, DOTS_SOURCE).withProperties(
                circleRadius(Expression.get(HALO_RADIUS_PROPERTY)),
                circleColor(Expression.toColor(Expression.get(SURFACE_PROPERTY))),
            ),
        )
        style.addLayer(
            CircleLayer(DOTS_LAYER, DOTS_SOURCE).withProperties(
                // Stationary points are larger; the colours come from the activity class (per-feature properties).
                circleRadius(Expression.get(RADIUS_PROPERTY)),
                circleColor(Expression.toColor(Expression.get(FILL_PROPERTY))),
                circleStrokeColor(Expression.toColor(Expression.get(RING_PROPERTY))),
                circleStrokeWidth(Expression.get(RING_WIDTH_PROPERTY)),
            ),
        )
    }

    /**
     * The track: a casing in the outline colour under the coloured line, so the colour reads on the light basemap. Unknown pieces are
     * dashed; MapLibre's dash pattern is not data-driven, so the solid and the dashed pieces each get a line layer and a casing layer,
     * split by the class filters. The dashed casing is dashed too, so the gaps show the basemap instead of a dark bar. Dashes have
     * butt caps (round caps would eat the gaps); solid pieces have round caps and joins.
     */
    private fun addLineLayers(style: Style) {
        val casingColor = Expression.toColor(Expression.literal(ActivityColors.lineCasing(dark = false)))
        val lineColor = Expression.toColor(Expression.get(COLOR_PROPERTY))
        style.addLayer(
            LineLayer(LINE_CASING_LAYER, LINE_SOURCE).withFilter(SOLID_FILTER)
                .withProperties(lineColor(casingColor), lineWidth(CASING_WIDTH), lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND)),
        )
        style.addLayer(
            LineLayer(LINE_DASHED_CASING_LAYER, LINE_SOURCE).withFilter(DASHED_FILTER)
                .withProperties(lineColor(casingColor), lineWidth(CASING_WIDTH), lineCap(Property.LINE_CAP_BUTT), lineJoin(Property.LINE_JOIN_ROUND), lineDasharray(CASING_DASH)),
        )
        style.addLayer(
            LineLayer(LINE_LAYER, LINE_SOURCE).withFilter(SOLID_FILTER)
                .withProperties(lineColor(lineColor), lineWidth(LINE_WIDTH), lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND)),
        )
        style.addLayer(
            LineLayer(LINE_DASHED_LAYER, LINE_SOURCE).withFilter(DASHED_FILTER)
                .withProperties(lineColor(lineColor), lineWidth(LINE_WIDTH), lineCap(Property.LINE_CAP_BUTT), lineJoin(Property.LINE_JOIN_ROUND), lineDasharray(LINE_DASH)),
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
                val radius = if (point.period != null) STATIONARY_RADIUS else FIX_RADIUS
                val style = ActivityColors.dotStyle(point.activityClass, dark = false) // the basemap is always light
                feature.addNumberProperty(RADIUS_PROPERTY, radius)
                feature.addStringProperty(FILL_PROPERTY, style.fill)
                feature.addStringProperty(RING_PROPERTY, style.ring)
                feature.addNumberProperty(RING_WIDTH_PROPERTY, style.ringWidth)
                feature.addStringProperty(SURFACE_PROPERTY, style.surface)
                feature.addNumberProperty(HALO_RADIUS_PROPERTY, radius + style.ringWidth / 2 + style.surfaceWidth)
                point.accuracyMeters?.let { feature.addNumberProperty(ACCURACY_PROPERTY, it) }
            }
        },
    )

    fun circles(features: MapFeatures): FeatureCollection = FeatureCollection.fromFeatures(
        features.circles.map { ring ->
            Feature.fromGeometry(Polygon.fromLngLats(listOf(ring.map { Point.fromLngLat(it.longitude, it.latitude) })))
        },
    )

    /** One feature per [LinePiece], with its class and the CSS colour of that class, so the layers need no per-class code. */
    fun line(features: MapFeatures): FeatureCollection = FeatureCollection.fromFeatures(
        features.line.map { piece ->
            Feature.fromGeometry(
                LineString.fromLngLats(listOf(piece.from, piece.to).map { Point.fromLngLat(it.longitude, it.latitude) }),
            ).also { feature ->
                feature.addStringProperty(CLASS_PROPERTY, piece.activityClass.name)
                feature.addStringProperty(COLOR_PROPERTY, ActivityColors.lineColor(piece.activityClass, dark = false)) // the basemap is always light
            }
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

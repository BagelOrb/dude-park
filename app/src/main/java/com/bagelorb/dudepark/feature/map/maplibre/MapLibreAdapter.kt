package com.bagelorb.dudepark.feature.map.maplibre

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.core.ui.ActivityColors
import com.bagelorb.dudepark.feature.map.CameraTarget
import com.bagelorb.dudepark.feature.map.GeoPoint
import com.bagelorb.dudepark.feature.map.LabelBand
import com.bagelorb.dudepark.feature.map.MapFeatures
import com.bagelorb.dudepark.feature.map.MapLayers
import com.bagelorb.dudepark.feature.map.SegmentTick
import com.bagelorb.dudepark.feature.map.endMillis
import com.bagelorb.dudepark.feature.map.fitMargin
import com.bagelorb.dudepark.feature.map.startMillis
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleOpacity
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeOpacity
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.fillColor
import org.maplibre.android.style.layers.PropertyFactory.fillOpacity
import org.maplibre.android.style.layers.PropertyFactory.fillOutlineColor
import org.maplibre.android.style.layers.PropertyFactory.iconAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.iconAnchor
import org.maplibre.android.style.layers.PropertyFactory.iconIgnorePlacement
import org.maplibre.android.style.layers.PropertyFactory.iconImage
import org.maplibre.android.style.layers.PropertyFactory.iconOffset
import org.maplibre.android.style.layers.PropertyFactory.iconRotate
import org.maplibre.android.style.layers.PropertyFactory.iconRotationAlignment
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineDasharray
import org.maplibre.android.style.layers.PropertyFactory.lineGapWidth
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineOpacity
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.layers.PropertyFactory.visibility
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon

/** Converts [MapFeatures] to MapLibre types and manages the sources and layers they live in. Not unit-tested: needs the native map. */
internal object MapLibreAdapter {
    const val STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"
    const val DOTS_LAYER = "loc-dots"
    private const val HALO_LAYER = "loc-dots-halo"
    private const val DOTS_SOURCE = "loc-dots-source"
    private const val LINE_SOURCE = "loc-line-source"
    private const val LINE_CASING_LAYER = "loc-line-casing"
    private const val LINE_DASHED_CASING_LAYER = "loc-line-dashed-casing"
    private const val LINE_LAYER = "loc-line"
    private const val LINE_DASHED_LAYER = "loc-line-dashed"
    const val PARKING_LAYER = "dudepark-parking-marks"
    /** The layers a tap on the track is looked up in. */
    val TAPPABLE_LINE_LAYERS = arrayOf(LINE_LAYER, LINE_DASHED_LAYER)
    private val TRACK_LAYERS = listOf(LINE_CASING_LAYER, LINE_DASHED_CASING_LAYER, LINE_LAYER, LINE_DASHED_LAYER)
    private const val HIGHLIGHT_SOURCE = "dudepark-selection-source"
    private const val HIGHLIGHT_LAYER = "dudepark-selection"
    private const val BAND_SOURCE = "dudepark-labels-source"
    private const val BAND_LAYER = "dudepark-labels"
    private const val DISAGREEMENT_SOURCE = "dudepark-disagreement-source"
    private const val DISAGREEMENT_LAYER = "dudepark-disagreement"
    private const val DISAGREEMENT_POINT_LAYER = "dudepark-disagreement-point"
    private const val PARKING_SOURCE = "dudepark-parking-source"
    private const val TICK_SOURCE = "dudepark-segment-ticks-source"
    private const val TICK_LAYER = "dudepark-segment-ticks"
    private const val CURSOR_SOURCE = "dudepark-cursor-source"
    private const val CURSOR_LAYER = "dudepark-cursor"
    private val OVERLAY_SOURCES = listOf(HIGHLIGHT_SOURCE, BAND_SOURCE, DISAGREEMENT_SOURCE, PARKING_SOURCE, TICK_SOURCE, CURSOR_SOURCE)
    private const val TICK_IMAGE = "dudepark-segment-tick"
    private const val PIN_IMAGE = "dudepark-parking-pin"
    private const val RING_IMAGE = "dudepark-dashed-ring"
    private const val END_PROPERTY = "tEnd"
    private const val BEARING_PROPERTY = "bearing"
    const val ID_PROPERTY = "id"
    /** The dark ink of the selection, the disagreement border and the marks: no status colour. */
    private const val MARK_COLOR = "#1f1f1f"
    private const val HIGHLIGHT_WIDTH = 18f
    private const val HIGHLIGHT_OPACITY = 0.25f
    private const val BAND_WIDTH = 10f
    /** The discs of a label or selection that lies inside one stop: wider than the stop's dot and halo, which cover its middle. */
    const val LABEL_DISC_RADIUS = 18f
    const val SELECTION_DISC_RADIUS = 24f
    private const val TICK_OFFSET = 17f
    private const val DIMMED_OPACITY = 0.25f
    private const val BAND_OPACITY = 0.35f
    private const val DISAGREEMENT_WIDTH = 2f
    private const val CLASS_PROPERTY = "class"
    private const val COLOR_PROPERTY = "color"
    private const val LINE_WIDTH = 3f
    private const val CASING_WIDTH = 5f
    /** MapLibre measures a dash pattern in line widths: 2 × 3 = 6 on, 6 off for the line, and the same lengths for the 5-wide casing. */
    private val LINE_DASH = arrayOf(2f, 2f)
    private val CASING_DASH = arrayOf(1.2f, 1.2f)
    private const val CIRCLES_SOURCE = "loc-circles-source"
    private const val CIRCLES_LAYER = "loc-circles"
    /** The accuracy circles stay neutral: colour means only activity. */
    private const val NEUTRAL_COLOR = "#757575"

    private val POINT_FILTER: Expression get() = Expression.eq(Expression.geometryType(), Expression.literal("Point"))

    /** Which features the solid and the dashed (Unknown) line layers draw: the dash pattern is not data-driven in MapLibre, so two layers split on the class. */
    val SOLID_FILTER: Expression = Expression.neq(Expression.get(CLASS_PROPERTY), Expression.literal(ActivityClass.UNKNOWN.name))
    val DASHED_FILTER: Expression = Expression.eq(Expression.get(CLASS_PROPERTY), Expression.literal(ActivityClass.UNKNOWN.name))

    /** Feature property holding the position of the loc in [MapFeatures.points]. */
    const val INDEX_PROPERTY = "index"
    private const val TIME_PROPERTY = "t"
    private const val ACCURACY_PROPERTY = "accuracy"
    private const val RADIUS_PROPERTY = "radius"
    private const val FILL_PROPERTY = "fill"
    private const val RING_PROPERTY = "ring"
    private const val RING_WIDTH_PROPERTY = "ringWidth"
    private const val HALO_RADIUS_PROPERTY = "haloRadius"
    private const val SURFACE_PROPERTY = "surface"
    private const val LOC_RADIUS = 6f
    private const val STATIONARY_RADIUS = 10f

    /** Zoom for a camera on one place, and for the empty map (the Netherlands). */
    private const val SINGLE_POINT_ZOOM = 16.0
    private const val DEFAULT_ZOOM = 6.0
    private val DEFAULT_CENTER = LatLng(52.1, 5.3)
    private const val FIT_PADDING_PX = 120

    /** Adds the (empty) sources and the line and dot layers to a freshly loaded [style]. */
    fun addLayers(style: Style, context: Context) {
        addImages(style, context)
        OVERLAY_SOURCES.forEach { style.addSource(GeoJsonSource(it)) }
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
        addTrackUnderlays(style)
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
        addOverlays(style)
    }

    /** What lies under the track: the selection's wide band, the label bands and the dashed disagreement border. */
    private fun addTrackUnderlays(style: Style) {
        fun band(id: String, source: String, width: Float, discRadius: Float, color: Expression, opacity: Float) {
            style.addLayer(
                LineLayer(id, source).withProperties(
                    lineColor(color), lineWidth(width), lineOpacity(opacity),
                    lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND),
                ),
            )
            // A selection or label inside a stop is one place: a disc instead of a line (a circle layer would mark every line vertex too).
            style.addLayer(
                CircleLayer("$id-point", source).withFilter(POINT_FILTER)
                    .withProperties(circleColor(color), circleRadius(discRadius), circleOpacity(opacity)),
            )
        }
        val dark = Expression.toColor(Expression.literal(MARK_COLOR))
        band(HIGHLIGHT_LAYER, HIGHLIGHT_SOURCE, HIGHLIGHT_WIDTH, SELECTION_DISC_RADIUS, dark, HIGHLIGHT_OPACITY)
        band(BAND_LAYER, BAND_SOURCE, BAND_WIDTH, LABEL_DISC_RADIUS, Expression.toColor(Expression.get(COLOR_PROPERTY)), BAND_OPACITY)
        style.addLayer(
            LineLayer(DISAGREEMENT_LAYER, DISAGREEMENT_SOURCE).withProperties(
                lineColor(dark), lineWidth(DISAGREEMENT_WIDTH), lineGapWidth(BAND_WIDTH), lineDasharray(CASING_DASH),
                lineCap(Property.LINE_CAP_BUTT), lineJoin(Property.LINE_JOIN_ROUND),
            ),
        )
    }

    /** What lies over the track: segment ticks, disagreement rings, parking pins and the playhead's cursor. */
    private fun addOverlays(style: Style) {
        style.addLayer(
            SymbolLayer(TICK_LAYER, TICK_SOURCE).withProperties(
                iconImage(TICK_IMAGE), iconRotate(Expression.get(BEARING_PROPERTY)), iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                // "Up" of the turned icon is away from the stop: off its dot and halo.
                iconOffset(arrayOf(0f, -TICK_OFFSET)), iconAllowOverlap(true), iconIgnorePlacement(true),
            ),
        )
        style.addLayer(
            SymbolLayer(DISAGREEMENT_POINT_LAYER, DISAGREEMENT_SOURCE).withFilter(POINT_FILTER)
                .withProperties(iconImage(RING_IMAGE), iconAllowOverlap(true), iconIgnorePlacement(true)),
        )
        style.addLayer(
            SymbolLayer(PARKING_LAYER, PARKING_SOURCE).withProperties(
                iconImage(PIN_IMAGE), iconAnchor(Property.ICON_ANCHOR_BOTTOM), iconAllowOverlap(true), iconIgnorePlacement(true),
            ),
        )
        style.addLayer(
            CircleLayer(CURSOR_LAYER, CURSOR_SOURCE).withProperties(
                circleRadius(7f), circleColor(Color.WHITE), circleStrokeColor(Color.parseColor(MARK_COLOR)), circleStrokeWidth(3f),
            ),
        )
    }

    /** The icons drawn in code: a bar across the line, a "P" pin and a dashed ring. */
    private fun addImages(style: Style, context: Context) {
        val metrics = context.resources.displayMetrics
        val density = metrics.density
        fun image(name: String, widthDp: Float, heightDp: Float, draw: Canvas.() -> Unit) {
            val bitmap = Bitmap.createBitmap(metrics, (widthDp * density).toInt(), (heightDp * density).toInt(), Bitmap.Config.ARGB_8888)
            Canvas(bitmap).apply { scale(density, density) }.draw()
            style.addImage(name, bitmap)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val dark = Color.parseColor(MARK_COLOR)
        image(TICK_IMAGE, 16f, 4f) {
            paint.style = Paint.Style.FILL
            paint.color = Color.WHITE
            drawRect(0f, 0f, 16f, 4f, paint)
            paint.color = dark
            drawRect(1f, 1f, 15f, 3f, paint)
        }
        image(PIN_IMAGE, 26f, 34f) {
            paint.style = Paint.Style.FILL
            paint.color = dark
            val tail = Path().apply {
                moveTo(5f, 20f)
                lineTo(13f, 34f)
                lineTo(21f, 20f)
                close()
            }
            drawPath(tail, paint)
            drawCircle(13f, 13f, 13f, paint)
            paint.color = Color.WHITE
            paint.textSize = 18f
            paint.textAlign = Paint.Align.CENTER
            paint.typeface = Typeface.DEFAULT_BOLD
            drawText("P", 13f, 19.5f, paint)
        }
        image(RING_IMAGE, 34f, 34f) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2f
            paint.color = dark
            paint.pathEffect = DashPathEffect(floatArrayOf(4f, 3f), 0f)
            drawCircle(17f, 17f, 15.5f, paint)
        }
        paint.pathEffect = null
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

    /** The `t` and `tEnd` properties count seconds from here: a float in the style keeps them exact, epoch millis would not. */
    private fun timeBase(features: MapFeatures): Long = features.points.firstOrNull()?.startMillis ?: 0L

    private fun seconds(millis: Long, base: Long): Float = (millis - base) / 1000f

    /** The bands of the labels, the disagreement stretches and the parking marks. */
    fun updateTruth(style: Style, bands: List<LabelBand>, disagreements: List<List<GeoPoint>>, marks: List<ParkingMark>) {
        style.getSourceAs<GeoJsonSource>(BAND_SOURCE)?.setGeoJson(
            FeatureCollection.fromFeatures(
                bands.map { band ->
                    pathFeature(band.path).also {
                        val color = ActivityColors.lineColor(band.labelClass.activityClass, dark = false)
                        it.addStringProperty(COLOR_PROPERTY, color)
                    }
                },
            ),
        )
        style.getSourceAs<GeoJsonSource>(DISAGREEMENT_SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(disagreements.map(::pathFeature)))
        style.getSourceAs<GeoJsonSource>(PARKING_SOURCE)?.setGeoJson(
            FeatureCollection.fromFeatures(
                marks.map { mark ->
                    Feature.fromGeometry(Point.fromLngLat(mark.longitude, mark.latitude)).also { it.addNumberProperty(ID_PROPERTY, mark.id) }
                },
            ),
        )
    }

    fun updateTicks(style: Style, ticks: List<SegmentTick>) {
        style.getSourceAs<GeoJsonSource>(TICK_SOURCE)?.setGeoJson(
            FeatureCollection.fromFeatures(
                ticks.map { tick ->
                    Feature.fromGeometry(Point.fromLngLat(tick.position.longitude, tick.position.latitude))
                        .also { it.addNumberProperty(BEARING_PROPERTY, tick.bearingDegrees) }
                },
            ),
        )
    }

    /** Highlights [path] and dims what is outside [selection] ([selectionOpacity]). */
    fun updateSelection(style: Style, features: MapFeatures, selection: Selection?, path: List<GeoPoint>) {
        style.getSourceAs<GeoJsonSource>(HIGHLIGHT_SOURCE)?.setGeoJson(
            FeatureCollection.fromFeatures(if (path.isEmpty()) emptyList() else listOf(pathFeature(path))),
        )
        fun opacity(dot: Boolean) = selectionOpacity(features, selection, dot)
        style.getLayer(DOTS_LAYER)?.setProperties(circleOpacity(opacity(dot = true)), circleStrokeOpacity(opacity(dot = true)))
        style.getLayer(HALO_LAYER)?.setProperties(circleOpacity(opacity(dot = true)))
        TRACK_LAYERS.forEach { style.getLayer(it)?.setProperties(lineOpacity(opacity(dot = false))) }
    }

    /**
     * The opacity of a dot or a line piece by its `t` and `tEnd`: full inside [selection] (and without one), [DIMMED_OPACITY]
     * outside. A dot is inside when its time touches the selection; a piece must share time with it, not only an end.
     */
    fun selectionOpacity(features: MapFeatures, selection: Selection?, dot: Boolean): Expression {
        if (selection == null) return Expression.literal(1f)
        val base = timeBase(features)
        val start = Expression.literal(seconds(selection.startMillis, base))
        val end = Expression.literal(seconds(selection.endMillis, base))
        val from = Expression.get(TIME_PROPERTY)
        val to = Expression.get(END_PROPERTY)
        val inside = if (dot) {
            Expression.all(Expression.lte(from, end), Expression.gte(to, start))
        } else {
            Expression.all(Expression.lt(from, end), Expression.gt(to, start))
        }
        return Expression.switchCase(inside, Expression.literal(1f), Expression.literal(DIMMED_OPACITY))
    }

    fun setCursor(style: Style, position: GeoPoint?) {
        style.getSourceAs<GeoJsonSource>(CURSOR_SOURCE)?.setGeoJson(
            FeatureCollection.fromFeatures(listOfNotNull(position?.let { Feature.fromGeometry(Point.fromLngLat(it.longitude, it.latitude)) })),
        )
    }

    fun setLayers(style: Style, layers: MapLayers) {
        fun show(ids: List<String>, shown: Boolean) = ids.forEach {
            style.getLayer(it)?.setProperties(visibility(if (shown) Property.VISIBLE else Property.NONE))
        }
        show(listOf(BAND_LAYER, "$BAND_LAYER-point"), layers.labels)
        show(TRACK_LAYERS + listOf(CIRCLES_LAYER, HALO_LAYER, DOTS_LAYER), layers.detection)
        show(listOf(DISAGREEMENT_LAYER, DISAGREEMENT_POINT_LAYER), layers.disagreement)
        show(listOf(PARKING_LAYER), layers.parking)
        show(listOf(TICK_LAYER), layers.ticks)
    }

    /** A line along [path], or a point when it is one place (GeoJSON lines need two positions). */
    private fun pathFeature(path: List<GeoPoint>): Feature = path.map { Point.fromLngLat(it.longitude, it.latitude) }.let {
        Feature.fromGeometry(if (it.size == 1) it.single() else LineString.fromLngLats(it))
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
                feature.addNumberProperty(TIME_PROPERTY, seconds(point.startMillis, timeBase(features)))
                feature.addNumberProperty(END_PROPERTY, seconds(point.endMillis, timeBase(features)))
                val radius = if (point.period != null) STATIONARY_RADIUS else LOC_RADIUS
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
        features.line.mapIndexed { index, piece ->
            Feature.fromGeometry(
                LineString.fromLngLats(listOf(piece.from, piece.to).map { Point.fromLngLat(it.longitude, it.latitude) }),
            ).also { feature ->
                feature.addStringProperty(CLASS_PROPERTY, piece.activityClass.name)
                feature.addStringProperty(COLOR_PROPERTY, ActivityColors.lineColor(piece.activityClass, dark = false)) // the basemap is always light
                feature.addNumberProperty(INDEX_PROPERTY, index)
                val from = features.points.getOrNull(index)
                val to = features.points.getOrNull(index + 1)
                if (from != null && to != null) {
                    feature.addNumberProperty(TIME_PROPERTY, seconds(from.endMillis, timeBase(features)))
                    feature.addNumberProperty(END_PROPERTY, seconds(to.startMillis, timeBase(features)))
                }
            }
        },
    )

    /**
     * Moves the camera to [target], keeping it centred above [bottomPadding] pixels of the [width] by [height] map. A move to a
     * point keeps the padding the map already has; a fit would leave its margins behind, so the padding is set again after it.
     */
    fun moveCamera(map: MapLibreMap, target: CameraTarget, width: Int, height: Int, bottomPadding: Float) {
        when (target) {
            CameraTarget.Default -> map.moveCamera(CameraUpdateFactory.newLatLngZoom(DEFAULT_CENTER, DEFAULT_ZOOM))
            is CameraTarget.Single ->
                map.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(target.point.latitude, target.point.longitude), SINGLE_POINT_ZOOM))
            is CameraTarget.Fit -> {
                val margin = fitMargin(width.toFloat(), height.toFloat(), bottomPadding, FIT_PADDING_PX)
                val bounds = LatLngBounds.from(target.north, target.east, target.south, target.west)
                map.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds, margin, margin, margin, margin + bottomPadding.toInt()))
                map.moveCamera(CameraUpdateFactory.paddingTo(0.0, 0.0, 0.0, bottomPadding.toDouble()))
            }
        }
    }
}

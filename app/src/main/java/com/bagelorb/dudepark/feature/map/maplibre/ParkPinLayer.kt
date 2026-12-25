package com.bagelorb.dudepark.feature.map.maplibre

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.ui.PinLook
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.iconAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.iconAnchor
import org.maplibre.android.style.layers.PropertyFactory.iconIgnorePlacement
import org.maplibre.android.style.layers.PropertyFactory.iconImage
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

/** The park pins on the map: one image per look, which each pin names, so a new look needs no new layer. */
internal object ParkPinLayer {
    const val LAYER = "dudepark-park-pins"
    const val ID_PROPERTY = "id"
    const val IMAGE_PROPERTY = "image"
    private const val SOURCE = "dudepark-park-pins-source"
    private const val WIDTH = 34f
    private const val HEIGHT = 44f
    private const val LOGO_SIZE = 20f
    private const val EDGE = 2f
    private const val NUMBER_SIZE = 17f

    /** Adds the (empty) pins to a style that has the track's layers: over all of them but the playhead's cursor. */
    fun add(style: Style) {
        style.addSource(GeoJsonSource(SOURCE))
        style.addLayerBelow(
            SymbolLayer(LAYER, SOURCE).withProperties(
                iconImage(Expression.get(IMAGE_PROPERTY)), iconAnchor(Property.ICON_ANCHOR_BOTTOM),
                iconAllowOverlap(true), iconIgnorePlacement(true),
            ),
            MapLibreAdapter.CURSOR_LAYER,
        )
    }

    fun update(style: Style, context: Context, pins: List<ParkPin>, looks: Map<Transport, PinLook>) {
        // Images first: a pin that names a missing one isn't drawn.
        looks.values.forEach { if (style.getImage(imageName(it)) == null) style.addImage(imageName(it), image(context, it)) }
        style.getSourceAs<GeoJsonSource>(SOURCE)?.setGeoJson(features(pins, looks))
    }

    fun features(pins: List<ParkPin>, looks: Map<Transport, PinLook>): FeatureCollection = FeatureCollection.fromFeatures(
        pins.map { pin ->
            Feature.fromGeometry(Point.fromLngLat(pin.longitude, pin.latitude)).also {
                it.addNumberProperty(ID_PROPERTY, pin.id)
                it.addStringProperty(IMAGE_PROPERTY, imageName(looks.getValue(pin.transport)))
            }
        },
    )

    fun imageName(look: PinLook): String = "dudepark-park-pin-${look.icon.option}-${look.color.option}"

    /** A drop in the look's colour with a white edge and a white logo; its tip, at the bottom, is the place. */
    fun image(context: Context, look: PinLook): Bitmap = drop(context, look.color.argb) { density ->
        val logo = checkNotNull(context.getDrawable(look.icon.drawable)).mutate()
        logo.setTint(Color.WHITE)
        val left = (WIDTH - LOGO_SIZE) / 2
        translate(left, left)
        // Bounds are whole pixels: draw in them, not in dp, or the logo is a few pixels coarse.
        scale(1 / density, 1 / density)
        logo.setBounds(0, 0, (LOGO_SIZE * density).toInt(), (LOGO_SIZE * density).toInt())
        logo.draw(this)
    }

    /** The same drop in [argb] with [number] on it. */
    fun numberImage(context: Context, number: Int, argb: Int): Bitmap = drop(context, argb) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.WHITE
        paint.textSize = NUMBER_SIZE
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.DEFAULT_BOLD
        drawText(number.toString(), WIDTH / 2, WIDTH / 2 - (paint.ascent() + paint.descent()) / 2, paint)
    }

    /** A drop in [argb] with a white edge, and what [draw] puts on it, in dp. */
    private fun drop(context: Context, argb: Int, draw: Canvas.(density: Float) -> Unit): Bitmap {
        val metrics = context.resources.displayMetrics
        val density = metrics.density
        val bitmap = Bitmap.createBitmap(metrics, (WIDTH * density).toInt(), (HEIGHT * density).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(density, density)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.WHITE
        canvas.drawPath(drop(inset = 0f), paint)
        paint.color = argb
        canvas.drawPath(drop(inset = EDGE), paint)
        canvas.draw(density)
        return bitmap
    }

    /** A circle that runs out in a tip at the bottom, [inset] from the edge of the image. */
    private fun drop(inset: Float) = Path().apply {
        arcTo(RectF(inset, inset, WIDTH - inset, WIDTH - inset), 145f, 250f)
        lineTo(WIDTH / 2, HEIGHT - inset * 1.5f)
        close()
    }
}

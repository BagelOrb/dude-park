package com.bagelorb.dudepark.feature.map.maplibre

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.ui.PinLook
import com.bagelorb.dudepark.domain.pins.standsAt
import com.bagelorb.dudepark.feature.map.GeoPoint
import com.bagelorb.dudepark.feature.map.ShownOverlays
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
    private const val CIRCLES_LAYER = "dudepark-park-pin-circles"
    private const val CIRCLES_SOURCE = "dudepark-park-pin-circles-source"
    private const val WIDTH = 34f
    private const val HEIGHT = 44f
    private const val LOGO_SIZE = 20f
    private const val EDGE = 2f
    private const val PICTURE_EDGE = 4f
    private const val NUMBER_SIZE = 17f
    private const val DASH = 4f

    /** Lets the map through, and still sets the logo off from it. */
    private const val GUESS_ALPHA = 0x99

    /** Adds the (empty) pins to a style that has the track's layers: over all of them but the playhead's cursor. */
    fun add(style: Style) {
        style.addSource(GeoJsonSource(SOURCE))
        style.addSource(GeoJsonSource(CIRCLES_SOURCE))
        style.addLayerAbove(AccuracyCircles.layer(CIRCLES_LAYER, CIRCLES_SOURCE), MapLibreAdapter.CIRCLES_LAYER)
        style.addLayerBelow(
            SymbolLayer(LAYER, SOURCE).withProperties(
                iconImage(Expression.get(IMAGE_PROPERTY)), iconAnchor(Property.ICON_ANCHOR_BOTTOM),
                iconAllowOverlap(true), iconIgnorePlacement(true),
            ),
            MapLibreAdapter.CURSOR_LAYER,
        )
    }

    fun update(style: Style, context: Context, overlays: ShownOverlays) {
        val (pins, looks) = overlays.pins to overlays.looks
        // Images first: a pin that names a missing one isn't drawn.
        pins.map { lookOf(it, looks) }.distinct()
            .forEach { if (style.getImage(imageName(it)) == null) style.addImage(imageName(it), image(context, it)) }
        style.getSourceAs<GeoJsonSource>(SOURCE)?.setGeoJson(features(pins, looks))
        style.getSourceAs<GeoJsonSource>(CIRCLES_SOURCE)?.setGeoJson(circles(pins, overlays.unknownAccuracyMeters))
    }

    /** How accurate each of the [pins] is; [unknownAccuracyMeters] where that is not known. */
    fun circles(pins: List<ParkPin>, unknownAccuracyMeters: Float): FeatureCollection = AccuracyCircles.around(
        pins.map { it.standsAt }.map { GeoPoint(it.latitude, it.longitude) to (it.accuracyMeters ?: unknownAccuracyMeters) },
    )

    fun features(pins: List<ParkPin>, looks: Map<Transport, PinLook>): FeatureCollection = FeatureCollection.fromFeatures(
        pins.map { pin ->
            Feature.fromGeometry(Point.fromLngLat(pin.standsAt.longitude, pin.standsAt.latitude)).also {
                it.addNumberProperty(ID_PROPERTY, pin.id)
                it.addStringProperty(IMAGE_PROPERTY, imageName(lookOf(pin, looks)))
            }
        },
    )

    private fun lookOf(pin: ParkPin, looks: Map<Transport, PinLook>) = looks.getValue(pin.transport).of(pin.vehicle)

    fun imageName(look: PinLook): String = listOfNotNull(
        "dudepark-park-pin", look.icon.option, look.color.option, look.picture?.key, "guess".takeIf { look.isGuess },
    ).joinToString("-")

    /**
     * A drop in the look's colour with a white edge and its picture or a white logo; its tip, at the bottom, is the place. That of a guess
     * is see-through with a dashed outline and a logo in the colour.
     */
    fun image(context: Context, look: PinLook): Bitmap {
        val picture = look.picture?.let { BitmapFactory.decodeByteArray(it.jpeg, 0, it.jpeg.size) }
        if (picture == null) return logoImage(context, look)
        return drop(context, look.color.argb, look.isGuess) { drawRound(picture, look.isGuess) }
    }

    /** Draws the middle of [picture] as a circle in the head of the drop, with the colour of the drop around it. */
    private fun Canvas.drawRound(picture: Bitmap, isGuess: Boolean) {
        val radius = WIDTH / 2 - PICTURE_EDGE
        val scale = 2 * radius / minOf(picture.width, picture.height)
        val shader = BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        shader.setLocalMatrix(
            Matrix().apply {
                setScale(scale, scale)
                postTranslate((WIDTH - picture.width * scale) / 2, (WIDTH - picture.height * scale) / 2)
            },
        )
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        paint.shader = shader
        if (isGuess) paint.alpha = GUESS_ALPHA
        drawCircle(WIDTH / 2, WIDTH / 2, radius, paint)
    }

    private fun logoImage(context: Context, look: PinLook): Bitmap = drop(context, look.color.argb, look.isGuess) { density ->
        val logo = checkNotNull(context.getDrawable(look.icon.drawable)).mutate()
        logo.setTint(if (look.isGuess) look.color.argb else Color.WHITE)
        val left = (WIDTH - LOGO_SIZE) / 2
        translate(left, left)
        // Bounds are whole pixels: draw in them, not in dp, or the logo is a few pixels coarse.
        scale(1 / density, 1 / density)
        logo.setBounds(0, 0, (LOGO_SIZE * density).toInt(), (LOGO_SIZE * density).toInt())
        logo.draw(this)
    }

    /** The drop of a guess in [argb] with [number] on it. */
    fun numberImage(context: Context, number: Int, argb: Int): Bitmap = drop(context, argb, isGuess = true) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = argb
        paint.textSize = NUMBER_SIZE
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.DEFAULT_BOLD
        drawText(number.toString(), WIDTH / 2, WIDTH / 2 - (paint.ascent() + paint.descent()) / 2, paint)
    }

    /** A drop in [argb] with a white edge, or a see-through one with its outline dashed, and what [draw] puts on it, in dp. */
    private fun drop(context: Context, argb: Int, isGuess: Boolean, draw: Canvas.(density: Float) -> Unit): Bitmap {
        val metrics = context.resources.displayMetrics
        val density = metrics.density
        val bitmap = Bitmap.createBitmap(metrics, (WIDTH * density).toInt(), (HEIGHT * density).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(density, density)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.WHITE
        if (isGuess) paint.alpha = GUESS_ALPHA
        canvas.drawPath(drop(inset = 0f), paint)
        paint.color = argb
        if (isGuess) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = EDGE
            paint.pathEffect = DashPathEffect(floatArrayOf(DASH, DASH), 0f)
        }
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

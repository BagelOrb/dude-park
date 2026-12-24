package com.bagelorb.dudepark.core.ui

import com.bagelorb.dudepark.core.model.ActivityClass

/** How a map dot is painted, as CSS colour strings that MapLibre reads from feature properties. */
data class DotStyle(
    val fill: String,
    /** The ring right around the fill: the relief outline, or the grey ring of an Unknown dot. */
    val ring: String,
    val ringWidth: Float,
    /** The surface-coloured ring outside [ring]; none (width 0) for an Unknown dot, whose grey ring replaces it. */
    val surface: String,
    val surfaceWidth: Float,
)

/** The colours of the five [ActivityClass]es for light and dark mode, as 0xAARRGGBB. Used by the map, the legend and the timeline. */
object ActivityColors {
    private const val GREY = 0xFF8A8A8A.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()

    fun fill(activityClass: ActivityClass, dark: Boolean): Int = when (activityClass) {
        ActivityClass.VEHICLE -> if (dark) 0xFF338CED.toInt() else 0xFF257DE0.toInt()
        ActivityClass.ON_FOOT -> if (dark) 0xFFE76624.toInt() else 0xFFF47230.toInt()
        ActivityClass.BICYCLE -> if (dark) 0xFF00A888.toInt() else 0xFF00B894.toInt()
        ActivityClass.STILL -> if (dark) 0xFF9C9C9C.toInt() else GREY
        ActivityClass.UNKNOWN -> WHITE
    }

    /** The 1 dp relief outline of a coloured dot: dark in light mode, white in dark mode, at 70 % alpha. */
    fun outline(dark: Boolean): Int = if (dark) 0xB3FFFFFF.toInt() else 0xB31F1F1F.toInt()

    /** The ring of an Unknown dot (and the legend swatch): grey in both modes. */
    fun unknownRing(): Int = GREY

    /** The 2 dp ring around every dot, in the surface colour. */
    fun surface(dark: Boolean): Int = if (dark) 0xFF1C1B1F.toInt() else WHITE

    fun dotStyle(activityClass: ActivityClass, dark: Boolean): DotStyle =
        if (activityClass == ActivityClass.UNKNOWN) {
            DotStyle(css(fill(activityClass, dark)), css(GREY), UNKNOWN_RING_DP, css(surface(dark)), surfaceWidth = 0f)
        } else {
            DotStyle(css(fill(activityClass, dark)), css(outline(dark)), OUTLINE_DP, css(surface(dark)), SURFACE_RING_DP)
        }

    /**
     * The colour of a piece of track in [activityClass] as a CSS string: the class fill, with grey for Unknown (whose dot fill is white).
     */
    fun lineColor(activityClass: ActivityClass, dark: Boolean): String =
        css(if (activityClass == ActivityClass.UNKNOWN) GREY else fill(activityClass, dark))

    /** The casing under the track: the dot's relief outline colour, as a CSS string. */
    fun lineCasing(dark: Boolean): String = css(outline(dark))

    private const val OUTLINE_DP = 1f
    private const val UNKNOWN_RING_DP = 1.5f
    private const val SURFACE_RING_DP = 2f

    private fun css(argb: Int): String {
        val alpha = argb ushr 24
        val red = (argb shr 16) and 0xFF
        val green = (argb shr 8) and 0xFF
        val blue = argb and 0xFF
        if (alpha == 0xFF) return "#%02x%02x%02x".format(red, green, blue)
        val opacity = "%.1f".format(java.util.Locale.ROOT, alpha / 255f)
        return "rgba($red,$green,$blue,$opacity)"
    }
}

package com.bagelorb.dudepark.feature.map.maplibre

/**
 * Tells when a map has to draw another frame because its view was resized. MapLibre takes on the new size only after it drew some frames
 * at the old one, and a map on which nothing moves draws none by itself, so it could stay out of proportion.
 */
internal class ResizeFrames {
    private var width = 0
    private var height = 0
    private var left = 0

    /** The view was laid out at this size; whether that asks for a frame. */
    fun onSize(width: Int, height: Int): Boolean {
        if (width <= 0 || height <= 0) return false
        if (width == this.width && height == this.height) return false
        this.width = width
        this.height = height
        left = FRAMES
        return true
    }

    /** A frame was drawn; whether another one has to follow. */
    fun onFrame(): Boolean {
        if (left == 0) return false
        left--
        return left > 0
    }

    private companion object {
        /** MapLibre waits for six; the others are for frames that were under way when the size changed. */
        const val FRAMES = 12
    }
}

package com.bagelorb.dudepark.feature.timeline

/** The lines written in an event's block, [blockPx] high: its name above its times, both on one line, or nothing when no line fits. */
fun eventText(name: String, times: String, blockPx: Float, linePx: Float, paddingPx: Float): List<String> = when {
    blockPx >= 2 * linePx + 2 * paddingPx -> listOf(name, times)
    blockPx >= linePx -> listOf("$name, $times")
    else -> emptyList()
}

/**
 * Where the text of a block from [topPx] to [bottomPx] starts: [paddingPx] below the block's top, or below the screen's while that top is
 * scrolled away, so that a long event keeps its name; it never leaves the block. A block too low for the padding has its text centred.
 */
fun eventTextTop(topPx: Float, bottomPx: Float, textPx: Float, paddingPx: Float): Float {
    val padding = minOf(paddingPx, (bottomPx - topPx - textPx) / 2)
    return minOf(maxOf(topPx, 0f) + padding, bottomPx - padding - textPx)
}

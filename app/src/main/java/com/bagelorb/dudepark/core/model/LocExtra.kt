package com.bagelorb.dudepark.core.model

/** Optional facts about a [Loc]. A loc without any has no [LocExtra], and nothing may require one. */
data class LocExtra(
    /** How far the loc's speed can be off (one σ, m/s), or null when unknown. */
    val speedAccuracyMetersPerSecond: Float?,
) {
    companion object {
        /** The extra info made of the values that are usable (finite, not negative), or null when there is none. */
        fun of(speedAccuracyMetersPerSecond: Float?): LocExtra? =
            speedAccuracyMetersPerSecond?.takeIf { it.isFinite() && it >= 0 }?.let(::LocExtra)
    }
}

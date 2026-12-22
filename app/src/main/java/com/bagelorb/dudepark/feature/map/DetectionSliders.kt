package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.settings.SettingDef
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.SettingType
import com.bagelorb.dudepark.core.settings.SettingsSpec
import java.math.BigDecimal
import java.math.MathContext
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/** The slider of one `detection.*` setting: its range from `defaults.json`, logarithmic where [logarithmic]. */
class DetectionSlider(val def: SettingDef, val logarithmic: Boolean) {
    /** Where [value] sits on the slider, 0 to 1. */
    private val min = requireNotNull(def.min) { "${def.key} has no minimum" }
    private val max = requireNotNull(def.max) { "${def.key} has no maximum" }

    fun position(value: Double): Float {
        val clamped = value.coerceIn(min, max)
        val position = if (logarithmic) ln(clamped / min) / ln(max / min) else (clamped - min) / (max - min)
        return position.toFloat()
    }

    /** The value at [position], inside the range, in the setting's type (`Int`, or `Double` with two significant figures). */
    fun value(position: Float): Any {
        val share = position.toDouble().coerceIn(0.0, 1.0)
        val raw = if (logarithmic) min * (max / min).pow(share) else min + share * (max - min)
        return if (def.type == SettingType.Int) {
            raw.roundToInt().coerceIn(min.toInt(), max.toInt())
        } else {
            BigDecimal(raw).round(MathContext(2)).toDouble().coerceIn(min, max)
        }
    }
}

fun detectionSliders(spec: SettingsSpec): List<DetectionSlider> =
    spec.defs.filter { it.group == DETECTION_GROUP }
        .map { DetectionSlider(it, logarithmic = it.key == SettingKeys.SIGNIFICANCE_PERCENT.name) }

private const val DETECTION_GROUP = "detection"

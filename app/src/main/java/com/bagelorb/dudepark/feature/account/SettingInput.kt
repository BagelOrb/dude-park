package com.bagelorb.dudepark.feature.account

import com.bagelorb.dudepark.core.settings.CheckResult
import com.bagelorb.dudepark.core.settings.SettingDef
import com.bagelorb.dudepark.core.settings.SettingType

/**
 * What the text typed into the dialog of [def] means: the typed value (range checked), or why it is no value. An empty date is "no date".
 */
fun checkSettingInput(def: SettingDef, text: String): CheckResult {
    val trimmed = text.trim()
    val raw: Any? = when (def.type) {
        SettingType.Int -> trimmed.toLongOrNull() ?: bigWholeNumber(trimmed)
        SettingType.Double -> trimmed.replace(',', '.').toDoubleOrNull()
        SettingType.Date -> trimmed.ifEmpty { null }
        SettingType.Bool, SettingType.Enum -> trimmed
    }
    return if (raw == null && def.type != SettingType.Date) CheckResult.Invalid("not a number") else def.check(raw)
}

/** A whole number too big for a Long is still a whole number, just out of any range: Infinity makes the range check say so. */
private fun bigWholeNumber(text: String): Double? =
    if (text.matches(Regex("-?\\d+"))) Double.POSITIVE_INFINITY * (if (text.startsWith("-")) -1 else 1) else null

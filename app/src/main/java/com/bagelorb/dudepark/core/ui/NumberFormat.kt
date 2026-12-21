package com.bagelorb.dudepark.core.ui

import java.math.BigDecimal

/** A number as short plain text: `5.0` is "5", `0.1` is "0.1" (no exponent, no trailing zeros). */
fun formatNumber(value: Double): String = BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()

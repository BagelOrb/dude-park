package com.bagelorb.dudepark.core.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class NumberFormatTest {
    @Test
    fun aWholeNumberHasNoDecimals() = assertEquals("5", formatNumber(5.0))

    @Test
    fun aFractionKeepsItsDecimals() = assertEquals("0.1", formatNumber(0.1))

    @Test
    fun noExponentIsUsed() = assertEquals("0.0001", formatNumber(0.0001))
}

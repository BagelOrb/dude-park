package com.bagelorb.dudepark.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class LabelClassTest {
    @Test
    fun theNamesAreTheStoredStringsAndEachMapsToTheActivityClassOfItsName() {
        val stored = listOf("VEHICLE", "BICYCLE", "ON_FOOT", "STILL")

        assertEquals(stored.map { it to it }, LabelClass.entries.map { it.name to it.activityClass.name })
    }
}

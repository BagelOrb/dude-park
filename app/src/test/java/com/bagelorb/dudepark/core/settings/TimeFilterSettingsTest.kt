package com.bagelorb.dudepark.core.settings

import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testSettingsSpec
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category

/** The time filter as the `map.*` settings describe it. */
@Category(TestKind.Logic::class)
class TimeFilterSettingsTest {
    private fun settings(vararg values: Pair<String, Any?>) = Settings.defaults(testSettingsSpec).withValues(values.toMap())!!

    @Test
    fun theDefaultSettingsMeanTheLast24Hours() {
        assertEquals(TimeFilter.Last24Hours, timeFilterOf(settings()))
    }

    @Test
    fun everyPresetRoundTripsThroughTheSettings() {
        listOf(TimeFilter.Today, TimeFilter.Last24Hours, TimeFilter.Last7Days, TimeFilter.All).forEach { filter ->
            assertEquals(filter, timeFilterOf(settings(*filter.toSettingValues().toList().toTypedArray())))
        }
    }

    @Test
    fun aCustomRangeRoundTripsThroughTheSettings() {
        val custom = TimeFilter.Custom(LocalDate.of(2026, 3, 3), LocalDate.of(2026, 3, 5))

        assertEquals(custom, timeFilterOf(settings(*custom.toSettingValues().toList().toTypedArray())))
    }

    @Test
    fun aCustomRangeWithoutBothDaysFallsBackToTheDefaultRange() {
        assertEquals(TimeFilter.Last24Hours, timeFilterOf(settings("map.timeRange" to "custom")))
        assertEquals(
            TimeFilter.Last24Hours,
            timeFilterOf(settings("map.timeRange" to "custom", "map.customFirstDay" to LocalDate.of(2026, 3, 3))),
        )
    }

    @Test
    fun aCustomRangeThatEndsBeforeItStartsFallsBackToTheDefaultRange() {
        val backwards = arrayOf("map.customFirstDay" to LocalDate.of(2026, 3, 5), "map.customLastDay" to LocalDate.of(2026, 3, 3))

        assertEquals(TimeFilter.Last24Hours, timeFilterOf(settings("map.timeRange" to "custom", *backwards)))
    }

    @Test
    fun aCustomDayThatTheDatePickerCannotShowIsNotAccepted() {
        for (day in listOf("+999999999-01-01", "-999999999-01-01", "1899-12-31", "2101-01-01")) {
            assertNull(day, Settings.defaults(testSettingsSpec).withValues(mapOf("map.customFirstDay" to day)))
        }
    }
}

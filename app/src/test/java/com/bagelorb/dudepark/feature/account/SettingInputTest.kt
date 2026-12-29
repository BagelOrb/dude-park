package com.bagelorb.dudepark.feature.account

import com.bagelorb.dudepark.core.settings.CheckResult
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testSettingsSpec
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

/** What the number dialog makes of the typed text. */
@Category(TestKind.Logic::class)
class SettingInputTest {
    private fun check(key: String, text: String) = checkSettingInput(testSettingsSpec.def(key), text)

    @Test
    fun aWholeNumberInsideTheRangeIsAccepted() {
        assertEquals(CheckResult.Ok(90), check("tracking.fixIntervalSeconds", " 90 "))
    }

    @Test
    fun theLimitsOfTheRangeAreAccepted() {
        assertEquals(CheckResult.Ok(10), check("tracking.fixIntervalSeconds", "10"))
        assertEquals(CheckResult.Ok(3600), check("tracking.fixIntervalSeconds", "3600"))
    }

    @Test
    fun aNumberOutsideTheRangeIsRefused() {
        assertTrue(check("tracking.fixIntervalSeconds", "9") is CheckResult.Invalid)
        assertTrue(check("tracking.fixIntervalSeconds", "3601") is CheckResult.Invalid)
        assertTrue(check("tracking.fixIntervalSeconds", "99999999999999999999") is CheckResult.Invalid)
    }

    @Test
    fun textThatIsNoWholeNumberIsRefusedForAnInt() {
        assertTrue(check("tracking.fixIntervalSeconds", "") is CheckResult.Invalid)
        assertTrue(check("tracking.fixIntervalSeconds", "abc") is CheckResult.Invalid)
        assertTrue(check("tracking.fixIntervalSeconds", "12.5") is CheckResult.Invalid)
    }

    @Test
    fun aDoubleTakesADotOrACommaAsTheDecimalSeparator() {
        assertEquals(CheckResult.Ok(2.5), check("detection.significancePercent", "2.5"))
        assertEquals(CheckResult.Ok(2.5), check("detection.significancePercent", "2,5"))
        assertTrue(check("detection.significancePercent", "25") is CheckResult.Invalid)
        assertTrue(check("detection.significancePercent", "NaN") is CheckResult.Invalid)
    }

    @Test
    fun aDateIsIsoOrEmptyForNone() {
        assertEquals(CheckResult.Ok(LocalDate.of(2026, 3, 1)), check("map.customFirstDay", "2026-03-01"))
        assertEquals(CheckResult.Ok(null), check("map.customFirstDay", "  "))
        assertTrue(check("map.customFirstDay", "1 March") is CheckResult.Invalid)
    }
}

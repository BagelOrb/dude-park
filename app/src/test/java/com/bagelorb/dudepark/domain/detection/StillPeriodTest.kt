package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.model.LocationFix
import com.bagelorb.dudepark.core.testing.aFix
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

/** The period σ and n_eff of docs/specs/still-period-gaps.md, with the correlation time of 5 minutes. */
class StillPeriodTest {
    private val t0 = Instant.parse("2026-01-01T10:00:00Z")
    private val tau = Duration.ofMinutes(5)

    private fun fix(accuracy: Float, seconds: Long) = aFix(accuracyMeters = accuracy, time = t0.plusSeconds(seconds))

    private fun periodOf(fixes: List<LocationFix>) = StillPeriod.of(fixes, tau)

    /** [count] fixes of [accuracy] metres evenly spread over [minutes]. */
    private fun spread(count: Int, accuracy: Float, minutes: Double) =
        (0 until count).map { fix(accuracy, Math.round(minutes * 60 * it / (count - 1))) }

    @Test
    fun oneFixKeepsItsAccuracy() {
        assertEquals(12f, periodOf(listOf(fix(12f, 0))).accuracyMeters, 1e-4f)
    }

    @Test
    fun fixesAtOneMomentGiveTheHarmonicMeanOfTheirVariancesWithNoGain() {
        // 2 / (1/6² + 1/12²) = 57.6, whose root is 7.589.
        assertEquals(7.589f, periodOf(listOf(fix(6f, 0), fix(12f, 0))).accuracyMeters, 0.001f)
    }

    @Test
    fun fixesAtLeastOneCorrelationTimeApartGiveTheFullRootNGain() {
        val period = periodOf((0L until 4L).map { fix(10f, it * 300) })

        assertEquals(5f, period.accuracyMeters, 1e-3f)
    }

    @Test
    fun seventeenFixesOf12MetresOver18MinutesGiveAbout5Point6Metres() {
        val period = periodOf(spread(17, 12f, 18.0))

        assertEquals(5.6f, period.accuracyMeters, 0.1f)
    }

    @Test
    fun sevenFixesOf16MetresOver6MinutesGiveAbout10Point8Metres() {
        val period = periodOf(spread(7, 16f, 6.0))

        assertEquals(10.8f, period.accuracyMeters, 0.1f)
    }

    @Test
    fun aThirtyMinuteGapAddsOneSampleNotSix() {
        assertEquals(2.0, periodOf(listOf(fix(10f, 0), fix(10f, 30 * 60))).effectiveSamples, 1e-9)
    }

    @Test
    fun aShortIntervalAddsItsFractionOfASample() {
        // 1 + 60/300 + 300/300 = 2.2
        assertEquals(2.2, periodOf(listOf(fix(10f, 0), fix(10f, 60), fix(10f, 360))).effectiveSamples, 1e-9)
    }

    @Test
    fun theWeightedMeanFavoursTheMoreAccurateFix() {
        val a = aFix(latitude = 52.0, accuracyMeters = 4f, time = t0)
        val b = aFix(latitude = 52.0001, accuracyMeters = 8f, time = t0.plusSeconds(60))

        // Weights 1/16 : 1/64 = 4 : 1.
        assertEquals(52.00002, periodOf(listOf(a, b)).latitude, 1e-9)
    }
}

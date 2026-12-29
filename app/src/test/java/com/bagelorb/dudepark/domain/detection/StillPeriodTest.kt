package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

/** The period σ and n_eff of docs/specs/still-period-gaps.md, with the correlation time of 5 minutes. */
@Category(TestKind.Logic::class)
class StillPeriodTest {
    private val t0 = Instant.parse("2026-01-01T10:00:00Z")
    private val tau = Duration.ofMinutes(5)

    private fun loc(accuracy: Float, seconds: Long) = aLoc(accuracyMeters = accuracy, time = t0.plusSeconds(seconds))

    private fun periodOf(locs: List<Loc>) = StillPeriod.of(locs, tau)

    /** [count] locs of [accuracy] metres evenly spread over [minutes]. */
    private fun spread(count: Int, accuracy: Float, minutes: Double) =
        (0 until count).map { loc(accuracy, Math.round(minutes * 60 * it / (count - 1))) }

    @Test
    fun oneLocKeepsItsAccuracy() {
        assertEquals(12f, periodOf(listOf(loc(12f, 0))).accuracyMeters, 1e-4f)
    }

    @Test
    fun locsAtOneMomentGiveTheHarmonicMeanOfTheirVariancesWithNoGain() {
        // 2 / (1/6² + 1/12²) = 57.6, whose root is 7.589.
        assertEquals(7.589f, periodOf(listOf(loc(6f, 0), loc(12f, 0))).accuracyMeters, 0.001f)
    }

    @Test
    fun locsManyCorrelationTimesApartGiveTheFullRootNGain() {
        val period = periodOf((0L until 4L).map { loc(10f, it * 3600) })

        assertEquals(5f, period.accuracyMeters, 1e-3f)
    }

    @Test
    fun seventeenLocsOf12MetresOver18MinutesGiveAbout7Point2Metres() {
        val period = periodOf(spread(17, 12f, 18.0))

        assertEquals(2.8, period.effectiveSamples, 0.05)
        assertEquals(7.2f, period.accuracyMeters, 0.1f)
    }

    @Test
    fun sevenLocsOf16MetresOver6MinutesGiveAbout12Point7Metres() {
        val period = periodOf(spread(7, 16f, 6.0))

        assertEquals(1.6, period.effectiveSamples, 0.05)
        assertEquals(12.7f, period.accuracyMeters, 0.1f)
    }

    @Test
    fun aThirtyMinuteGapAddsLessThanOneSample() {
        // 1 + tanh(30 / 10)
        assertEquals(1.99505, periodOf(listOf(loc(10f, 0), loc(10f, 30 * 60))).effectiveSamples, 1e-5)
    }

    @Test
    fun anIntervalAddsTheHyperbolicTangentOfHalfItsLengthInCorrelationTimes() {
        // 1 + tanh(60/600) + tanh(300/600) = 1 + 0.099668 + 0.462117
        assertEquals(1.561785, periodOf(listOf(loc(10f, 0), loc(10f, 60), loc(10f, 360))).effectiveSamples, 1e-6)
    }

    @Test
    fun theWeightedMeanFavoursTheMoreAccurateLoc() {
        val a = aLoc(latitude = 52.0, accuracyMeters = 4f, time = t0)
        val b = aLoc(latitude = 52.0001, accuracyMeters = 8f, time = t0.plusSeconds(60))

        // Weights 1/16 : 1/64 = 4 : 1.
        assertEquals(52.00002, periodOf(listOf(a, b)).latitude, 1e-9)
    }
}

package com.bagelorb.dudepark.domain.labels

import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.core.model.TimeWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AgreementTest {
    private val s = 1_000L
    private val all = TimeWindow(null, null)

    private fun label(from: Long, to: Long, cls: LabelClass) = Label(1, from * s, to * s, cls, null, 0, 0)

    private fun span(from: Long, to: Long, detected: Detected) = DetectedSpan(from * s, to * s, detected)

    // Vehicle 0–100 s, Still 100–200 s. Detection: Vehicle 0–60, Still 60–80, Unknown 80–120, Still 120–180, nothing after 180.
    private val labels = listOf(label(0, 100, LabelClass.VEHICLE), label(100, 200, LabelClass.STILL))
    private val spans = listOf(
        span(0, 60, Detected.VEHICLE), span(60, 80, Detected.STILL), span(80, 120, Detected.UNKNOWN), span(120, 180, Detected.STILL),
    )

    @Test
    fun aHandMadeCaseGivesTheKnownConfusionMatrix() {
        val result = Agreement.compute(labels, spans, all)

        assertEquals(60 * s, result.millis(LabelClass.VEHICLE, Detected.VEHICLE))
        assertEquals(20 * s, result.millis(LabelClass.VEHICLE, Detected.STILL))
        assertEquals(20 * s, result.millis(LabelClass.VEHICLE, Detected.UNKNOWN))
        assertEquals(20 * s, result.millis(LabelClass.STILL, Detected.UNKNOWN))
        assertEquals(60 * s, result.millis(LabelClass.STILL, Detected.STILL))
        assertEquals(20 * s, result.millis(LabelClass.STILL, Detected.NOT_COVERED))
        assertEquals(0L, result.millis(LabelClass.STILL, Detected.VEHICLE))
    }

    @Test
    fun agreementIsTheDiagonalOverTheTimeDetectionGivesAClass() {
        val result = Agreement.compute(labels, spans, all)

        assertEquals(120.0 / 140.0, checkNotNull(result.agreement), 1e-12) // 60 + 60 agree, of 60 + 20 + 60
    }

    @Test
    fun unknownAndNotCoveredAreReportedSeparately() {
        val result = Agreement.compute(labels, spans, all)

        assertEquals(40 * s, result.unknownMillis)
        assertEquals(20 * s, result.notCoveredMillis)
        assertEquals(200 * s, result.labelledMillis)
    }

    @Test
    fun noLabelsGiveNoLabelledTimeNotZeroPercent() {
        assertNull(Agreement.compute(emptyList(), spans, all).agreement)
    }

    @Test
    fun labelsWhereDetectionIsOnlyUnknownGiveNoLabelledTimeEither() {
        val result = Agreement.compute(listOf(label(0, 100, LabelClass.VEHICLE)), listOf(span(0, 100, Detected.UNKNOWN)), all)

        assertNull(result.agreement)
        assertEquals(100 * s, result.unknownMillis)
    }

    @Test
    fun labelsAndSpansAreClippedToTheWindow() {
        val result = Agreement.compute(labels, spans, TimeWindow(50 * s, 110 * s))

        assertEquals(10 * s, result.millis(LabelClass.VEHICLE, Detected.VEHICLE)) // 50–60
        assertEquals(60 * s, result.labelledMillis)
    }
}

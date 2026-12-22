package com.bagelorb.dudepark.feature.timeline

import com.bagelorb.dudepark.domain.labels.Stretch
import org.junit.Assert.assertEquals
import org.junit.Test

class RecordingGapsTest {
    private val minute = 60_000L

    @Test
    fun onlyIntervalsLongerThanTheMaximumGapAreHatched() {
        val times = longArrayOf(0, 5 * minute, 10 * minute + 1, 30 * minute)

        assertEquals(
            listOf(Stretch(5 * minute, 10 * minute + 1), Stretch(10 * minute + 1, 30 * minute)),
            recordingGaps(times, 5 * minute),
        )
    }

    @Test
    fun noRecordsOrOneHasNoGap() {
        assertEquals(emptyList<Stretch>(), recordingGaps(longArrayOf(), minute))
        assertEquals(emptyList<Stretch>(), recordingGaps(longArrayOf(5), minute))
    }

    @Test
    fun theVisibleGapsAreTheOverlappingOnes() {
        val gaps = listOf(Stretch(0, 10), Stretch(20, 30), Stretch(40, 50))

        assertEquals(listOf(Stretch(20, 30)), gaps.visibleStretches(15, 35))
        assertEquals(gaps, gaps.visibleStretches(9, 41))
        assertEquals(emptyList<Stretch>(), gaps.visibleStretches(10, 20))
    }
}

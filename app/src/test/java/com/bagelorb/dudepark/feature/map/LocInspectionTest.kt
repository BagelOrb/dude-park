package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.analysedTrackOf
import com.bagelorb.dudepark.domain.detection.TrackPoint
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class LocInspectionTest {
    private val t0 = Instant.parse("2026-01-01T10:00:00Z")
    private val locs = listOf(
        aLoc(latitude = 52.0, time = t0),
        aLoc(latitude = 52.001, time = t0.plusSeconds(60)),
        aLoc(latitude = 52.003, time = t0.plusSeconds(180)),
    )
    private val estimate = ActivityEstimate(t0.plusSeconds(30), mapOf(ActivityType.STILL to 90))

    @Test
    fun aLocShowsItsEstimateItsAgeAndItsNeighbours() {
        val inspection = inspectLoc(locs, t0.plusSeconds(60), listOf(estimate), Duration.ofMinutes(2))!!

        assertEquals(locs[1], inspection.loc)
        assertEquals(estimate, inspection.estimate)
        assertEquals(Duration.ofSeconds(30), inspection.estimateAge)
        assertEquals(111.2, inspection.previousMeters!!, 0.2)
        assertEquals(Duration.ofSeconds(60), inspection.sincePrevious)
        assertEquals(222.4, inspection.nextMeters!!, 0.4)
        assertEquals(Duration.ofSeconds(120), inspection.untilNext)
    }

    @Test
    fun theFirstAndLastLocHaveNoNeighbourOnThatSide() {
        assertNull(inspectLoc(locs, t0, emptyList(), Duration.ofMinutes(2))!!.previousMeters)
        assertNull(inspectLoc(locs, t0.plusSeconds(180), emptyList(), Duration.ofMinutes(2))!!.untilNext)
        assertNull(inspectLoc(locs, t0.plusSeconds(1), emptyList(), Duration.ofMinutes(2)))
    }

    @Test
    fun aLocShowsItsClassItsPeriodAndItsEvidence() {
        val track = analysedTrackOf(locs.map { TrackPoint.Single(it) }, listOf(estimate))

        val activity = inspectLoc(locs, t0.plusSeconds(60), listOf(estimate), Duration.ofMinutes(2), track)!!.activity!!

        assertEquals(track.points[1].activityClass, activity.activityClass)
        assertEquals(track.periods.single(), activity.period)
        assertEquals(track.evidenceOf(1).way!!.shares(), activity.evidence.way!!.shares())
        assertNull(activity.evidence.speed)
    }

    @Test
    fun aLocThatIsNoPointOfTheTrackHasNoActivity() {
        val track = analysedTrackOf(listOf(TrackPoint.Single(locs[0])))

        assertNull(inspectLoc(locs, t0.plusSeconds(60), emptyList(), Duration.ofMinutes(2), track)!!.activity)
    }
}

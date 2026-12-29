package com.bagelorb.dudepark.domain.classification

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityClass.BICYCLE
import com.bagelorb.dudepark.core.model.ActivityClass.ON_FOOT
import com.bagelorb.dudepark.core.model.ActivityClass.STILL
import com.bagelorb.dudepark.core.model.ActivityClass.VEHICLE
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.ClassCorrection
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.domain.detection.TrackPoint
import java.time.Duration
import java.time.Instant
import kotlin.coroutines.cancellation.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

/** The classification of hand-written tracks: positions are metres north of a fixed point, times seconds after a fixed moment. */
@Category(TestKind.Logic::class)
class ClassifyActivityTest {
    private val start = Instant.parse("2026-03-01T08:00:00Z")

    private fun at(seconds: Int): Instant = start.plusSeconds(seconds.toLong())

    private fun loc(seconds: Int, north: Double = 0.0, speed: Float? = null, accuracy: Float? = 10f) = Loc(
        latitude = 52.0 + north / METERS_PER_DEGREE,
        longitude = 5.0,
        accuracyMeters = accuracy,
        altitudeMeters = null,
        speedMetersPerSecond = speed,
        bearingDegrees = null,
        time = at(seconds),
        provider = "gps",
        extra = null,
    )

    private fun dot(seconds: Int, north: Double = 0.0, speed: Float? = null, accuracy: Float? = 10f) =
        TrackPoint.Single(loc(seconds, north, speed, accuracy))

    private fun stop(from: Int, to: Int, north: Double = 0.0) =
        TrackPoint.Stationary(52.0 + north / METERS_PER_DEGREE, 5.0, at(from), at(to), locCount = 5, accuracyMeters = 5f)

    private fun estimate(seconds: Int, type: ActivityType, confidence: Int = 90) = ActivityEstimate(at(seconds), mapOf(type to confidence))

    private fun classify(
        points: List<TrackPoint>,
        estimates: List<ActivityEstimate> = emptyList(),
        settings: ClassificationSettings = testClassification,
    ) = classifyActivity(points, estimates, settings)

    private fun period(from: Int, to: Int, activityClass: ActivityClass) =
        ActivityPeriod(at(from).toEpochMilli(), at(to).toEpochMilli(), activityClass)

    /** Locs every minute going north at [speed] m/s. */
    private fun ride(minutes: IntRange, speed: Double, fromNorth: Double = 0.0) = minutes.map {
        dot(it * 60, fromNorth + (it - minutes.first) * 60 * speed, speed.toFloat())
    }

    @Test
    fun aTrackWithNoPointsHasNothing() {
        val result = classify(emptyList())

        assertEquals(emptyList<ActivityClass>(), result.pointClasses)
        assertEquals(emptyList<ActivityClass?>(), result.pieceClasses)
        assertEquals(emptyList<ActivityPeriod>(), result.periods)
    }

    @Test
    fun oneLocAloneIsStillAndHasNoPeriodOfAnyLength() {
        val result = classify(listOf(dot(0, accuracy = null)))

        assertEquals(listOf(STILL), result.pointClasses)
        assertEquals(emptyList<ActivityPeriod>(), result.periods)
    }

    @Test
    fun aLocAloneIsWhatItsSpeedSays() {
        assertEquals(listOf(VEHICLE), classify(listOf(dot(0, speed = 25f))).pointClasses)
    }

    @Test
    fun aLocAloneIsWhatItsEstimateSaysWhenThatIsFresh() {
        val bicycle = estimate(-60, ActivityType.ON_BICYCLE)

        assertEquals(listOf(BICYCLE), classify(listOf(dot(0)), listOf(bicycle)).pointClasses)
        assertEquals(listOf(STILL), classify(listOf(dot(0)), listOf(estimate(-121, ActivityType.ON_BICYCLE))).pointClasses)
    }

    @Test
    fun aRideIsOnePeriodAndItsDotsAndPiecesHaveItsClass() {
        val result = classify(ride(0..10, speed = 4.5))

        assertEquals(List(11) { BICYCLE }, result.pointClasses)
        assertEquals(List(10) { BICYCLE }, result.pieceClasses)
        assertEquals(listOf(period(0, 600, BICYCLE)), result.periods)
    }

    @Test
    fun aLongerTimeThanTheGapIsUntrackedAndSplitsThePeriods() {
        val first = ride(0..5, speed = 1.3)
        val second = ride(11..16, speed = 1.3, fromNorth = 2000.0)

        val result = classify(first + second)

        assertNull(result.pieceClasses[5])
        assertEquals(listOf(period(0, 300, ON_FOOT), period(660, 960, ON_FOOT)), result.periods)
    }

    @Test
    fun exactlyTheGapIsStillTracked() {
        val result = classify(listOf(dot(0), dot(300, 400.0)))

        assertEquals(1, result.periods.size)
    }

    @Test
    fun locsWithoutAnyEvidenceAreStill() {
        val points = listOf(dot(0, accuracy = 0f), dot(0, accuracy = null), dot(0), dot(0))

        val result = classify(points)

        assertEquals(List(4) { STILL }, result.pointClasses)
        assertEquals(List(3) { STILL }, result.pieceClasses)
        assertEquals(emptyList<ActivityPeriod>(), result.periods)
    }

    @Test
    fun withAllWeightsAtZeroEverythingIsStill() {
        val deaf = testClassification.copy(speedWeight = 0.0, distanceWeight = 0.0, estimateWeight = 0.0)
        val estimates = listOf(estimate(0, ActivityType.IN_VEHICLE))

        val result = classify(ride(0..30, speed = 15.0), estimates, deaf)

        assertEquals(List(31) { STILL }, result.pointClasses)
    }

    @Test
    fun aLoneLocWithinAStopBeforeItTakesTheClassOfItsSurroundings() {
        val points = listOf(stop(0, 600), dot(300, 30.0, speed = 9f), dot(660, 100.0))

        val result = classify(points)

        assertEquals(listOf(STILL, STILL, STILL), result.pointClasses)
        assertEquals(listOf(STILL, STILL), result.pieceClasses)
        assertEquals(listOf(period(0, 660, STILL)), result.periods)
    }

    @Test
    fun periodsStayApartWithoutOverlapWhenNothingIsAbsorbed() {
        val never = testClassification.copy(minPeriod = java.time.Duration.ZERO, typicalPeriod = java.time.Duration.ofMinutes(1))
        val points = listOf(stop(0, 600), dot(300, speed = 20f), dot(330, speed = 0f)) + ride(11..15, speed = 14.0)

        val periods = classify(points, settings = never).periods

        assertTrue(periods.all { it.startMillis < it.endMillis })
        assertTrue(periods.zipWithNext().all { (a, b) -> a.endMillis <= b.startMillis && a.activityClass != b.activityClass })
    }

    @Test
    fun aShortPeriodIsAbsorbedByItsNeighbours() {
        val eager = testClassification.copy(typicalPeriod = java.time.Duration.ofMinutes(1))
        // A walk of five minutes, one minute of driving and a walk again.
        val points = ride(0..5, 1.3) + ride(6..6, 13.0, fromNorth = 1170.0) + ride(7..12, 1.3, fromNorth = 1248.0)

        assertEquals(3, classify(points, settings = eager.copy(minPeriod = java.time.Duration.ZERO)).periods.size)
        assertEquals(listOf(period(0, 720, ON_FOOT)), classify(points, settings = eager).periods)
    }

    @Test
    fun aShortPeriodWithNoTrackedNeighbourStays() {
        val result = classify(listOf(dot(0, speed = 10f), dot(30, 300.0, speed = 10f), dot(900, 300.0)))

        assertEquals(period(0, 30, VEHICLE), result.periods.first())
    }

    @Test
    fun estimatesDecideWhereSpeedsSayLittle() {
        val points = (0..10).map { dot(it * 60, it * 270.0) } // 4.5 m/s, no speeds
        val driving = (0..10).map { estimate(it * 60, ActivityType.IN_VEHICLE) }

        assertEquals(listOf(period(0, 600, VEHICLE)), classify(points, driving).periods)
        assertEquals(listOf(period(0, 600, BICYCLE)), classify(points).periods)
    }

    @Test
    fun theEvidenceOfALocIsGivenPerKind() {
        val points = listOf(dot(0, speed = 13f), dot(60, 78.0, speed = 13f))
        val result = classify(points, listOf(estimate(0, ActivityType.ON_BICYCLE)))

        val evidence = result.evidenceOf(0)

        assertEquals(VEHICLE, evidence.speed!!.best())
        assertEquals(ON_FOOT, evidence.way!!.best())
        assertEquals(BICYCLE, evidence.estimate!!.best())
    }

    @Test
    fun theWayToAndFromALocCountsOnceNotOncePerNeighbour() {
        val points = listOf(dot(0), dot(60, 78.0), dot(120, 156.0))
        val result = classify(points, settings = testClassification.copy(distanceWindow = Duration.ZERO))

        val one = result.evidenceOf(0).way!!.shares()
        val both = result.evidenceOf(1).way!!.shares()

        CLASSES.forEach { assertEquals(one.getValue(it), both.getValue(it), 1e-3) }
    }

    @Test
    fun aLocWithoutASpeedOrAnEstimateHasNoneOfThoseEvidences() {
        val evidence = classify(listOf(dot(0))).evidenceOf(0)

        assertNull(evidence.speed)
        assertNull(evidence.way)
        assertNull(evidence.estimate)
    }

    @Test
    fun cancellingThrows() {
        assertThrows(CancellationException::class.java) {
            classifyActivity(ride(0..3, 1.0), emptyList(), testClassification) { throw CancellationException() }
        }
    }

    @Test
    fun aWeekOfLocsEveryTenSecondsIsQuick() {
        val points = (0 until 60_000).map { dot(it * 10, it * 13.0, speed = 1.3f) }
        val estimates = (0 until 10_000).map { estimate(it * 60, ActivityType.WALKING) }

        val began = System.nanoTime()
        val result = classify(points, estimates)
        val seconds = (System.nanoTime() - began) / 1e9

        println("Classified 60000 locs and 10000 estimates in $seconds s")
        assertEquals(1, result.periods.size)
        assertTrue("$seconds s", seconds < 20)
    }

    private fun ClassScores.best(): ActivityClass = CLASSES.maxBy { get(it) }

    /** Ten minutes of riding and then ten of driving. */
    private fun rideAndDrive(corrections: List<ClassCorrection>) = classifyActivity(
        ride(0..10, 4.5) + ride(11..20, 15.0, fromNorth = 3300.0),
        (0..20).map { estimate(it * 60, if (it <= 10) ActivityType.ON_BICYCLE else ActivityType.IN_VEHICLE) }, testClassification, corrections,
    )

    private fun correctionOf(period: ActivityPeriod, activityClass: ActivityClass, id: Long = 1) =
        ClassCorrection(id, period.startMillis, period.endMillis, activityClass, id)

    @Test
    fun aCorrectedPeriodJoinsTheOneBesideIt() {
        val (first, second) = rideAndDrive(emptyList()).periods
        assertEquals(listOf(BICYCLE, VEHICLE), listOf(first.activityClass, second.activityClass))

        val corrected = rideAndDrive(listOf(correctionOf(first, VEHICLE)))

        assertEquals(listOf(period(0, 1200, VEHICLE)), corrected.periods)
        assertEquals(setOf(VEHICLE), corrected.pointClasses.toSet())
        assertEquals(setOf<ActivityClass?>(VEHICLE), corrected.pieceClasses.toSet())
    }

    @Test
    fun ofTwoCorrectionsTheLastCounts() {
        val whole = period(0, 1200, VEHICLE)

        assertEquals(
            listOf(whole.copy(activityClass = ON_FOOT)),
            rideAndDrive(listOf(correctionOf(whole, VEHICLE), correctionOf(whole, ON_FOOT, id = 2))).periods,
        )
    }

    @Test
    fun aCorrectionGivesAnUntrackedPieceNoClass() {
        val points = listOf(dot(0), dot(60), dot(3600), dot(3660))

        val corrected = classifyActivity(points, emptyList(), testClassification, listOf(correctionOf(period(0, 3660, STILL), VEHICLE)))

        assertEquals(listOf(VEHICLE, null, VEHICLE), corrected.pieceClasses)
        assertEquals(listOf(period(0, 60, VEHICLE), period(3600, 3660, VEHICLE)), corrected.periods)
    }

    @Test
    fun aStopThatACorrectionOnlyTouchesKeepsItsClass() {
        val corrected = classifyActivity(listOf(stop(0, 3600)), emptyList(), testClassification, listOf(correctionOf(period(3000, 3600, STILL), VEHICLE)))

        assertEquals(listOf(period(0, 3600, STILL)), corrected.periods)
    }
    private companion object {
        const val METERS_PER_DEGREE = 111_195.0
    }
}

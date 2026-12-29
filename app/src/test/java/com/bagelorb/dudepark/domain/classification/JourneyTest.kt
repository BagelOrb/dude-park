package com.bagelorb.dudepark.domain.classification

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityClass.BICYCLE
import com.bagelorb.dudepark.core.model.ActivityClass.ON_FOOT
import com.bagelorb.dudepark.core.model.ActivityClass.STILL
import com.bagelorb.dudepark.core.model.ActivityClass.VEHICLE
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.testing.TestKind
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

/** The journeys of docs/specs/activity-classification.md, each over [SEEDS], through the real detection with the shipped settings. */
@Category(TestKind.Logic::class)
class JourneyTest {
    private val commute = listOf(Leg(ON_FOOT, 10, 4.8), Leg(BICYCLE, 20, 16.0), Leg(ON_FOOT, 5, 4.8), Leg(STILL, 60, 0.0))

    private fun drive(kmh: Double, minutes: Int = 12) = Leg(VEHICLE, minutes, kmh)

    private fun halt(activityClass: ActivityClass, minutes: Int) = Leg(activityClass, minutes, 0.0)

    /**
     * Fails listing every seed whose periods are not of the [classes] in order, or whose changes are more than 2 minutes from the
     * [edges] (in minutes).
     */
    private fun assertPeriods(classes: List<ActivityClass>, edges: List<Int> = emptyList(), journey: (seed: Int) -> SimulatedJourney) {
        val failures = SEEDS.mapNotNull { seed ->
            val periods = journey(seed).classify().periods
            val changes = periods.drop(1).map { (it.startMillis - JOURNEY_START.toEpochMilli()) / 60_000.0 }
            val isRight = periods.map { it.activityClass } == classes &&
                (edges.isEmpty() || changes.zip(edges).all { (change, edge) -> abs(change - edge) <= 2 })
            if (isRight) null else "seed $seed: ${periods.map { it.activityClass }} changing at $changes"
        }
        assertEquals("", failures.joinToString("\n"))
    }

    private fun assertPeriods(journey: Journey, classes: List<ActivityClass>, edges: List<Int> = emptyList()) =
        assertPeriods(classes, edges) { journey.simulate(it) }

    private val commuteClasses = listOf(ON_FOOT, BICYCLE, ON_FOOT, STILL)
    private val commuteEdges = listOf(10, 30, 35)

    @Test
    fun journey1WalkRideWalkAndWorkWithEstimates() =
        assertPeriods(Journey(commute, estimates = honestEstimates), commuteClasses, commuteEdges)

    @Test
    fun journey1WalkRideWalkAndWorkWithoutEstimates() = assertPeriods(Journey(commute), commuteClasses, commuteEdges)

    @Test
    fun journey2ATrainRideWithStopsIsOneVehiclePeriod() {
        val train = listOf(
            drive(90.0), halt(VEHICLE, 3), drive(100.0, 10), halt(VEHICLE, 1), drive(80.0, 9), halt(VEHICLE, 2), drive(110.0, 9),
        )

        assertPeriods(Journey(train, estimates = honestEstimates), listOf(VEHICLE))
    }

    @Test
    fun journey3ADriveWithTwoMinutesAtALightIsOneVehiclePeriod() =
        assertPeriods(Journey(listOf(drive(50.0), halt(VEHICLE, 2), drive(45.0))), listOf(VEHICLE))

    @Test
    fun journey4ADriveParkingAndADriveAreThreePeriods() = assertPeriods(
        Journey(listOf(drive(50.0), halt(STILL, 30), drive(45.0))), listOf(VEHICLE, STILL, VEHICLE), listOf(12, 42),
    )

    @Test
    fun journey4bEightMinutesParkedAreAPeriodToo() = assertPeriods(
        Journey(listOf(drive(50.0), halt(STILL, 8), drive(45.0))), listOf(VEHICLE, STILL, VEHICLE), listOf(12, 20),
    )

    @Test
    fun journey5TwoWrongEstimatesOnABicycleChangeNothing() {
        val blips = EstimateModel { _, minute, _ ->
            if (minute == 9 || minute == 20) confidencesFor(VEHICLE, sure = 85) else confidencesFor(BICYCLE, sure = 70, doubt = 10)
        }

        assertPeriods(Journey(listOf(Leg(BICYCLE, 30, 17.0)), estimates = blips), listOf(BICYCLE))
    }

    @Test
    fun journey6ADayAtHomeIsOneStillPeriod() {
        val vague = EstimateModel { _, _, random ->
            when {
                random.nextDouble() < 0.2 -> mapOf(ActivityType.TILTING to 100)
                random.nextDouble() < 0.25 -> mapOf(ActivityType.UNKNOWN to 40)
                else -> confidencesFor(STILL, sure = 90, doubt = 3)
            }
        }

        assertPeriods(Journey(listOf(halt(STILL, 480)), accuracy = 25.0, estimates = vague), listOf(STILL))
    }

    @Test
    fun journey7WithoutSpeedsOrEstimates90KilometresAnHourIsAVehicle() =
        assertPeriods(Journey(listOf(drive(90.0, 20)), hasSpeeds = false), listOf(VEHICLE))

    @Test
    fun journey8TwoWalksAnUntrackedHourApartAreTwoPeriods() {
        val walk = listOf(Leg(ON_FOOT, 15, 4.8))

        assertPeriods(listOf(ON_FOOT, ON_FOOT)) { seed ->
            val both = Journey(walk).simulate(seed) + Journey(walk, startMinute = 75, startMeters = 3000.0).simulate(seed + 1000)
            val periods = both.classify().periods
            assertEquals(
                "seed $seed", listOf(15.0, 75.0),
                listOf(periods.first().endMillis, periods.last().startMillis).map {
                    (it - JOURNEY_START.toEpochMilli()) / 60_000.0
                },
            )
            both
        }
    }

    @Test
    fun journey9OneLocAloneIsStill() {
        for (seed in SEEDS) {
            val result = Journey(listOf(halt(STILL, 0))).simulate(seed).classify()

            assertEquals("seed $seed", listOf(STILL), result.pointClasses)
        }
    }

    @Test
    fun journey10AStrollIsOnFoot() = assertPeriods(Journey(listOf(Leg(ON_FOOT, 20, 3.0))), listOf(ON_FOOT))

    @Test
    fun journey11TheCommuteAtTenSecondsWithEstimates() =
        assertPeriods(Journey(commute, secondsPerLoc = 10, estimates = honestEstimates), commuteClasses, commuteEdges)

    @Test
    fun journey11TheCommuteAtTenSecondsWithoutEstimates() =
        assertPeriods(Journey(commute, secondsPerLoc = 10), commuteClasses, commuteEdges)

    @Test
    fun journey12AFastTrainIsAVehicleWhenGoogleHasNoIdea() {
        for (kmh in listOf(120.0, 160.0, 220.0, 300.0)) {
            val train = listOf(drive(kmh, 15))

            assertPeriods(Journey(train, secondsPerLoc = 20, estimates = { _, _, _ -> CLUELESS }), listOf(VEHICLE))
            assertPeriods(Journey(train, secondsPerLoc = 20), listOf(VEHICLE))
        }
    }

    @Test
    fun journey13WalkingThroughAFastTrainIsStillAVehicle() {
        val walking = EstimateModel { _, _, _ -> confidencesFor(ON_FOOT, sure = 95, doubt = 1) }

        assertPeriods(Journey(listOf(drive(160.0, 15)), secondsPerLoc = 20, estimates = walking), listOf(VEHICLE))
    }

    @Test
    fun journey14ADriveThatStartsAtBicycleSpeedIsOneVehiclePeriod() {
        val late = EstimateModel { _, minute, _ -> if (minute >= 10) confidencesFor(VEHICLE, sure = 90) else CLUELESS }

        assertPeriods(Journey(listOf(drive(20.0, 8), drive(35.0, 8)), secondsPerLoc = 20, hasSpeeds = false, estimates = late), listOf(VEHICLE))
    }

    @Test
    fun journey15ABicycleRideStraightIntoADriveAreTwoPeriods() {
        for (seconds in listOf(20, 60)) {
            val legs = listOf(Leg(BICYCLE, 15, 16.0), drive(45.0, 15))

            assertPeriods(Journey(legs, secondsPerLoc = seconds, hasSpeeds = false), listOf(BICYCLE, VEHICLE), listOf(15))
        }
    }

    private companion object {
        val SEEDS = 0 until 40
    }
}

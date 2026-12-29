package com.bagelorb.dudepark.domain.pins

import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.testing.SimulatedLog
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testDetection
import com.bagelorb.dudepark.core.track.TrackLog
import com.bagelorb.dudepark.core.track.Tuning
import com.bagelorb.dudepark.core.track.analyseTrack
import com.bagelorb.dudepark.domain.classification.testClassification
import com.bagelorb.dudepark.domain.detection.activityClass
import com.bagelorb.dudepark.domain.detection.distanceMeters
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

/** The trips of simulated logs, through the detection the app runs. */
@Category(TestKind.Logic::class)
class TripsTest {
    private val rules = ParkPinRules(
        minTripMeters = 300.0, nearMeters = 100.0, takeMeters = 500.0, minStop = Duration.ofMinutes(5),
        maxGap = Duration.ofMinutes(5), maxBridgeGap = Duration.ofMinutes(30), walkMetersPerMinute = 120.0, runMetersPerMinute = 300.0,
        estimateLag = Duration.ofMinutes(3), lateStartWalk = Duration.ofMinutes(1),
    )

    private fun trips(log: SimulatedLog, closed: Boolean = false, cutAtStart: Boolean = false): List<Trip> {
        val track = analyseTrack(
            TrackLog(null, TimeFilter.All, TimeWindow(null, null), log.locs, log.estimates),
            Tuning(testDetection, mergeStationary = true, testClassification),
        )
        val estimates = track.points.map { it.estimate?.activityClass() }
        return tripsOf(RiddenTrack(track.points.map { it.point }, track.pieces, estimates), rules, log.now, closed, cutAtStart)
    }

    private fun assertAt(east: Double, north: Double, place: Place, within: Double = 50.0) {
        val meters = distanceMeters(SimulatedLog.latitudeOf(north), SimulatedLog.longitudeOf(east), place.latitude, place.longitude)
        assertTrue("$meters m off", meters <= within)
    }

    @Test
    fun aDriveBetweenTwoStopsIsOneTripFromTheFirstToTheSecond() {
        val trip = trips(SimulatedLog().stay(20).drive(10).stay(20)).single()

        assertEquals(Transport.VEHICLE, trip.transport)
        assertTrue(trip.ended)
        assertAt(0.0, 0.0, trip.starts.first())
        assertAt(6000.0, 0.0, trip.end)
    }

    @Test
    fun aRideIsABicycleTrip() {
        assertEquals(listOf(Transport.BICYCLE), trips(SimulatedLog().stay(20).cycle(10).stay(20)).map { it.transport })
    }

    @Test
    fun walkingIsNoTrip() {
        assertEquals(emptyList<Trip>(), trips(SimulatedLog().stay(20).walk(15).stay(20)))
    }

    @Test
    fun aTripEndsOnlyAfterTheMinimumStop() {
        assertEquals(false, trips(SimulatedLog().stay(20).drive(10).stay(3)).single().ended)
        assertEquals(true, trips(SimulatedLog().stay(20).drive(10).stay(6)).single().ended)
    }

    @Test
    fun stoppingTheTrackingEndsTheTrip() {
        val trip = trips(SimulatedLog().stay(20).drive(10), closed = true).single()

        assertTrue(trip.ended)
        assertAt(6000.0, 0.0, trip.end)
    }

    @Test
    fun aShortStopOnTheWayDoesNotEndTheTrip() {
        val trip = trips(SimulatedLog().stay(20).drive(10).stay(3, ActivityType.IN_VEHICLE).drive(10).stay(20)).single()

        assertAt(0.0, 0.0, trip.starts.first())
        assertAt(12_000.0, 0.0, trip.end)
    }

    @Test
    fun aLongStopMakesTwoTripsWhateverGoogleSays() {
        val trips = trips(SimulatedLog().stay(20).drive(10).stay(15, ActivityType.IN_VEHICLE).drive(10).stay(20))

        assertEquals(2, trips.size)
        assertAt(6000.0, 0.0, trips[0].end)
        assertAt(6000.0, 0.0, trips[1].starts.first())
    }

    @Test
    fun theCarIsWhereTheWalkBegins() {
        val trip = trips(SimulatedLog().stay(20).drive(10).walk(10).stay(20)).single()

        assertAt(6000.0, 0.0, trip.end, within = 100.0)
    }

    @Test
    fun aClassThatLagsBehindDoesNotMoveTheStartOrTheEnd() {
        val log = SimulatedLog().stay(20)
            .go(2, 600.0, type = ActivityType.STILL).drive(8)
            .go(2, 600.0, type = ActivityType.UNKNOWN).stay(20)

        val trip = trips(log).single()

        assertAt(0.0, 0.0, trip.starts.first())
        assertAt(7200.0, 0.0, trip.end)
    }

    @Test
    fun aWrongEstimateWhileStandingStillIsNoTrip() {
        assertEquals(emptyList<Trip>(), trips(SimulatedLog().stay(20).stay(10, ActivityType.IN_VEHICLE).stay(20)))
    }

    @Test
    fun aRideGoesOnThroughATunnel() {
        val trip = trips(SimulatedLog().stay(20).drive(10).unrecorded(12, eastMeters = 7000.0).drive(10).stay(20)).single()

        assertAt(0.0, 0.0, trip.starts.first())
        assertAt(19_000.0, 0.0, trip.end)
    }

    @Test
    fun parkingWithTheRecordingOffIsNoTunnel() {
        val trips = trips(SimulatedLog().stay(20).drive(10).unrecorded(20).stay(1).drive(10).stay(20))

        assertEquals(2, trips.size)
        assertAt(6000.0, 0.0, trips[0].end)
        assertAt(6000.0, 0.0, trips[1].starts.first())
    }

    @Test
    fun aMomentOfTheOtherClassWithinARideIsNoTrip() {
        val trip = trips(SimulatedLog().stay(20).cycle(12).drive(3, eastPerMinute = 250.0).cycle(12).stay(20)).single()

        assertEquals(Transport.BICYCLE, trip.transport)
        assertAt(6750.0, 0.0, trip.end)
    }

    @Test
    fun theStartIsUnknownWhereTheLogWasCut() {
        assertEquals(emptyList<Place>(), trips(SimulatedLog().drive(10).stay(20), cutAtStart = true).single().starts)
        assertAt(600.0, 0.0, trips(SimulatedLog().drive(10).stay(20)).single().starts.first())
    }

    @Test
    fun anEmptyLogHasNoTrips() {
        assertEquals(emptyList<Trip>(), trips(SimulatedLog()))
    }
}

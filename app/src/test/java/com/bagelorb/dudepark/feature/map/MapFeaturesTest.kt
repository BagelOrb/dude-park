package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.analysedTrackOf
import com.bagelorb.dudepark.core.testing.testDetection
import com.bagelorb.dudepark.domain.detection.TrackMove
import com.bagelorb.dudepark.domain.detection.TrackPoint
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class MapFeaturesTest {
    private fun featuresOf(locs: List<Loc>, estimates: List<ActivityEstimate> = emptyList()) =
        buildMapFeatures(locs.map { TrackPoint.Single(it) }, estimates, testDetection.estimateMaxAge, testDetection.maxGap)

    @Test
    fun noLocsGiveNoFeaturesAndTheDefaultCamera() {
        val features = featuresOf(emptyList())

        assertTrue(features.points.isEmpty())
        assertTrue(features.line.isEmpty())
        assertEquals(CameraTarget.Default, features.camera)
    }

    @Test
    fun oneLocGivesOnePointNoLineAndACameraOnThatPoint() {
        val features = featuresOf(
            listOf(aLoc(latitude = 52.37, longitude = 4.89, accuracyMeters = 5f, time = Instant.parse("2026-01-01T10:00:00Z"))),
        )

        assertEquals(
            listOf(MapPoint(GeoPoint(52.37, 4.89), Instant.parse("2026-01-01T10:00:00Z"), 5f, activityClass = ActivityClass.STILL)),
            features.points,
        )
        assertTrue(features.line.isEmpty())
        assertEquals(CameraTarget.Single(GeoPoint(52.37, 4.89)), features.camera)
    }

    @Test
    fun manyLocsGiveAPointEachAndTheLineThroughThemInTimeOrder() {
        val features = featuresOf(
            listOf(
                aLoc(latitude = 52.0, longitude = 5.0, time = Instant.parse("2026-01-01T10:00:00Z")),
                aLoc(latitude = 52.5, longitude = 4.0, time = Instant.parse("2026-01-01T10:01:00Z")),
                aLoc(latitude = 51.0, longitude = 6.0, time = Instant.parse("2026-01-01T10:02:00Z")),
            ),
        )

        assertEquals(3, features.points.size)
        assertEquals(listOf(GeoPoint(52.0, 5.0), GeoPoint(52.5, 4.0), GeoPoint(51.0, 6.0)), features.line.map { it.from } + features.line.last().to)
    }

    @Test
    fun unorderedLocsAreSortedByTimeInPointsAndLine() {
        val features = featuresOf(
            listOf(
                aLoc(latitude = 3.0, time = Instant.parse("2026-01-01T10:02:00Z")),
                aLoc(latitude = 1.0, time = Instant.parse("2026-01-01T10:00:00Z")),
                aLoc(latitude = 2.0, time = Instant.parse("2026-01-01T10:01:00Z")),
            ),
        )

        assertEquals(listOf(1.0, 2.0, 3.0), features.points.map { it.position.latitude })
        assertEquals(listOf(1.0, 2.0, 3.0), features.line.map { it.from.latitude } + features.line.last().to.latitude)
    }

    @Test
    fun theCameraFitsTheBoundingBoxOfAllLocs() {
        val features = featuresOf(
            listOf(
                aLoc(latitude = 52.0, longitude = 5.0, time = Instant.parse("2026-01-01T10:00:00Z")),
                aLoc(latitude = 52.5, longitude = 4.0, time = Instant.parse("2026-01-01T10:01:00Z")),
                aLoc(latitude = 51.0, longitude = 6.0, time = Instant.parse("2026-01-01T10:02:00Z")),
            ),
        )

        assertEquals(CameraTarget.Fit(south = 51.0, west = 4.0, north = 52.5, east = 6.0), features.camera)
    }

    @Test
    fun anUnknownAccuracyStaysNull() {
        val features = featuresOf(listOf(aLoc(accuracyMeters = null)))

        assertEquals(null, features.points.single().accuracyMeters)
    }

    @Test
    fun locsAtTheSamePlaceStillGiveASinglePointCamera() {
        val features = featuresOf(
            listOf(
                aLoc(latitude = 52.0, longitude = 5.0, time = Instant.parse("2026-01-01T10:00:00Z")),
                aLoc(latitude = 52.0, longitude = 5.0, time = Instant.parse("2026-01-01T10:01:00Z")),
            ),
        )

        assertEquals(CameraTarget.Single(GeoPoint(52.0, 5.0)), features.camera)
    }

    @Test
    fun locsUnder100MetresApartGetAStreetLevelCameraOnTheirMiddleInsteadOfAnExtremeFit() {
        val features = featuresOf(
            listOf(
                aLoc(latitude = 52.0000, longitude = 5.0000, time = Instant.parse("2026-01-01T10:00:00Z")),
                aLoc(latitude = 52.0009765625, longitude = 5.0009765625, time = Instant.parse("2026-01-01T10:01:00Z")),
            ),
        )

        assertEquals(CameraTarget.Single(GeoPoint(52.00048828125, 5.00048828125)), features.camera)
    }

    @Test
    fun locsAboutAKilometreApartAreStillFitted() {
        val features = featuresOf(
            listOf(
                aLoc(latitude = 52.00, longitude = 5.00, time = Instant.parse("2026-01-01T10:00:00Z")),
                aLoc(latitude = 52.01, longitude = 5.01, time = Instant.parse("2026-01-01T10:01:00Z")),
            ),
        )

        assertEquals(CameraTarget.Fit(south = 52.00, west = 5.00, north = 52.01, east = 5.01), features.camera)
    }

    @Test
    fun eachLocGetsTheEstimateThatBelongsToItOrNone() {
        val estimate = ActivityEstimate(Instant.parse("2026-01-01T10:00:30Z"), mapOf(ActivityType.WALKING to 80))
        val later = ActivityEstimate(Instant.parse("2026-01-01T10:02:00Z"), mapOf(ActivityType.STILL to 90))

        val points = featuresOf(
            listOf(aLoc(time = Instant.parse("2026-01-01T10:01:00Z")), aLoc(time = Instant.parse("2026-01-01T10:05:00Z"))),
            listOf(later, estimate),
        ).points

        assertEquals(listOf<ActivityEstimate?>(estimate, null), points.map { it.activity })
    }

    @Test
    fun aLocWithoutAMatchingEstimateHasNone() {
        val tooOld = ActivityEstimate(Instant.parse("2026-01-01T09:00:00Z"), mapOf(ActivityType.STILL to 90))

        val points = featuresOf(listOf(aLoc(time = Instant.parse("2026-01-01T10:00:00Z"))), listOf(tooOld)).points

        assertNull(points.single().activity)
    }

    private fun at(time: String) = Instant.parse("2026-01-01T$time:00Z")

    private fun single(time: String, latitude: Double = 52.0, move: TrackMove? = null) =
        TrackPoint.Single(aLoc(latitude = latitude, time = at(time)), move)

    @Test
    fun pointsAndPiecesTakeTheClassTheClassificationGivesThem() {
        val points = listOf(single("10:00"), single("10:01", 52.001), single("10:02", 52.002))
        val estimates = listOf(ActivityEstimate(at("10:00"), mapOf(ActivityType.WALKING to 90)))

        val track = analysedTrackOf(points, estimates)
        val features = buildMapFeatures(track)

        assertEquals(track.points.map { it.activityClass }, features.points.map { it.activityClass })
        assertEquals(track.pieces.map { it.activityClass }, features.line.map { it.activityClass })
        assertEquals(List(2) { ActivityClass.ON_FOOT }, features.line.map { it.activityClass })
    }

    @Test
    fun aPieceAcrossMoreThanTheMaxGapIsUntrackedAndMarkedOnThePointBeforeIt() {
        val features = buildMapFeatures(analysedTrackOf(listOf(single("10:00"), single("10:06", 52.1))))

        assertNull(features.line.single().activityClass)
        assertEquals(listOf(true, false), features.points.map { it.untrackedAfter })
    }

    @Test
    fun aPieceAcrossExactlyTheMaxGapIsTracked() {
        val features = buildMapFeatures(analysedTrackOf(listOf(single("10:00"), single("10:05", 52.1))))

        assertEquals(listOf(false, false), features.points.map { it.untrackedAfter })
    }

    @Test
    fun thePiecesOfAMoveCarryItAndAPieceLeavingItDoesNot() {
        val walk = TrackMove(at("10:00"), at("10:01"), 0.0, 80.0)

        val features = buildMapFeatures(analysedTrackOf(listOf(single("10:00", move = walk), single("10:01", move = walk), single("10:02"))))

        assertEquals(listOf(walk, null), features.line.map { it.move })
    }

    @Test
    fun thereIsOnePieceLessThanThereArePointsAndEachJoinsSuccessivePoints() {
        val features = buildMapFeatures(analysedTrackOf(listOf(single("10:00", 1.0), single("10:01", 2.0), single("10:02", 3.0))))

        assertEquals(
            listOf(GeoPoint(1.0, 5.0) to GeoPoint(2.0, 5.0), GeoPoint(2.0, 5.0) to GeoPoint(3.0, 5.0)),
            features.line.map { it.from to it.to },
        )
    }

    private val stationary = TrackPoint.Stationary(
        latitude = 52.0,
        longitude = 5.0,
        time = Instant.parse("2026-01-01T10:00:00Z"),
        endTime = Instant.parse("2026-01-01T10:30:00Z"),
        locCount = 31,
        accuracyMeters = 6f,
    )

    @Test
    fun aStationaryPointBecomesOnePointWithItsPeriodAndTheStartTime() {
        val point = buildMapFeatures(listOf(stationary), estimateMaxAge = testDetection.estimateMaxAge, maxGap = testDetection.maxGap).points.single()

        assertEquals(
            MapPoint(
                GeoPoint(52.0, 5.0),
                Instant.parse("2026-01-01T10:00:00Z"),
                6f,
                period = StationaryPeriod(Instant.parse("2026-01-01T10:30:00Z"), 31),
                activityClass = ActivityClass.STILL,
            ),
            point,
        )
    }

    @Test
    fun aStationaryPointCarriesItsOutlierCountToTheTapCard() {
        val point = buildMapFeatures(listOf(stationary.copy(outlierCount = 2)), estimateMaxAge = testDetection.estimateMaxAge, maxGap = testDetection.maxGap).points.single()

        assertEquals(2, point.period?.outlierCount)
    }

    @Test
    fun aStationaryPointGetsTheEstimateAtItsStartNotAtItsEnd() {
        val atStart = ActivityEstimate(Instant.parse("2026-01-01T09:59:30Z"), mapOf(ActivityType.WALKING to 70))
        val atEnd = ActivityEstimate(Instant.parse("2026-01-01T10:29:30Z"), mapOf(ActivityType.STILL to 95))

        val point = buildMapFeatures(listOf(stationary), listOf(atStart, atEnd), testDetection.estimateMaxAge, testDetection.maxGap).points.single()

        assertEquals(atStart, point.activity)
    }

    @Test
    fun aStationaryPointGetsAnAccuracyCircleOfThePeriodAccuracy() {
        val features = buildMapFeatures(listOf(stationary), estimateMaxAge = testDetection.estimateMaxAge, maxGap = testDetection.maxGap)

        assertEquals(listOf(accuracyCircle(GeoPoint(52.0, 5.0), 6.0)), features.circles)
    }

    @Test
    fun theLineAndCameraCoverStationaryAndSinglePointsInTimeOrder() {
        val later = TrackPoint.Single(aLoc(latitude = 53.0, longitude = 6.0, time = Instant.parse("2026-01-01T11:00:00Z")))

        val features = buildMapFeatures(listOf(later, stationary), estimateMaxAge = testDetection.estimateMaxAge, maxGap = testDetection.maxGap)

        assertEquals(listOf(GeoPoint(52.0, 5.0), GeoPoint(53.0, 6.0)), features.line.map { it.from } + features.line.last().to)
        assertEquals(CameraTarget.Fit(south = 52.0, west = 5.0, north = 53.0, east = 6.0), features.camera)
    }

    @Test
    fun buildingTheFeaturesCanBeCancelled() {
        val points = listOf(com.bagelorb.dudepark.domain.detection.TrackPoint.Single(aLoc()))

        org.junit.Assert.assertThrows(java.util.concurrent.CancellationException::class.java) {
            buildMapFeatures(points, estimateMaxAge = java.time.Duration.ofMinutes(2), maxGap = java.time.Duration.ofMinutes(5)) {
                throw java.util.concurrent.CancellationException()
            }
        }
    }
}

package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.LocationFix
import com.bagelorb.dudepark.core.testing.aFix
import com.bagelorb.dudepark.core.testing.testDetection
import com.bagelorb.dudepark.domain.detection.TrackMove
import com.bagelorb.dudepark.domain.detection.TrackPoint
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MapFeaturesTest {
    private fun featuresOf(fixes: List<LocationFix>, estimates: List<ActivityEstimate> = emptyList()) =
        buildMapFeatures(fixes.map { TrackPoint.Single(it) }, estimates, testDetection.estimateMaxAge, testDetection.maxGap)

    @Test
    fun noFixesGiveNoFeaturesAndTheDefaultCamera() {
        val features = featuresOf(emptyList())

        assertTrue(features.points.isEmpty())
        assertTrue(features.line.isEmpty())
        assertEquals(CameraTarget.Default, features.camera)
    }

    @Test
    fun oneFixGivesOnePointNoLineAndACameraOnThatPoint() {
        val features = featuresOf(
            listOf(aFix(latitude = 52.37, longitude = 4.89, accuracyMeters = 5f, time = Instant.parse("2026-01-01T10:00:00Z"))),
        )

        assertEquals(
            listOf(FixPoint(GeoPoint(52.37, 4.89), Instant.parse("2026-01-01T10:00:00Z"), 5f)),
            features.points,
        )
        assertTrue(features.line.isEmpty())
        assertEquals(CameraTarget.Single(GeoPoint(52.37, 4.89)), features.camera)
    }

    @Test
    fun manyFixesGiveAPointEachAndTheLineThroughThemInTimeOrder() {
        val features = featuresOf(
            listOf(
                aFix(latitude = 52.0, longitude = 5.0, time = Instant.parse("2026-01-01T10:00:00Z")),
                aFix(latitude = 52.5, longitude = 4.0, time = Instant.parse("2026-01-01T10:01:00Z")),
                aFix(latitude = 51.0, longitude = 6.0, time = Instant.parse("2026-01-01T10:02:00Z")),
            ),
        )

        assertEquals(3, features.points.size)
        assertEquals(listOf(GeoPoint(52.0, 5.0), GeoPoint(52.5, 4.0), GeoPoint(51.0, 6.0)), features.line.map { it.from } + features.line.last().to)
    }

    @Test
    fun unorderedFixesAreSortedByTimeInPointsAndLine() {
        val features = featuresOf(
            listOf(
                aFix(latitude = 3.0, time = Instant.parse("2026-01-01T10:02:00Z")),
                aFix(latitude = 1.0, time = Instant.parse("2026-01-01T10:00:00Z")),
                aFix(latitude = 2.0, time = Instant.parse("2026-01-01T10:01:00Z")),
            ),
        )

        assertEquals(listOf(1.0, 2.0, 3.0), features.points.map { it.position.latitude })
        assertEquals(listOf(1.0, 2.0, 3.0), features.line.map { it.from.latitude } + features.line.last().to.latitude)
    }

    @Test
    fun theCameraFitsTheBoundingBoxOfAllFixes() {
        val features = featuresOf(
            listOf(
                aFix(latitude = 52.0, longitude = 5.0, time = Instant.parse("2026-01-01T10:00:00Z")),
                aFix(latitude = 52.5, longitude = 4.0, time = Instant.parse("2026-01-01T10:01:00Z")),
                aFix(latitude = 51.0, longitude = 6.0, time = Instant.parse("2026-01-01T10:02:00Z")),
            ),
        )

        assertEquals(CameraTarget.Fit(south = 51.0, west = 4.0, north = 52.5, east = 6.0), features.camera)
    }

    @Test
    fun anUnknownAccuracyStaysNull() {
        val features = featuresOf(listOf(aFix(accuracyMeters = null)))

        assertEquals(null, features.points.single().accuracyMeters)
    }

    @Test
    fun fixesAtTheSamePlaceStillGiveASinglePointCamera() {
        val features = featuresOf(
            listOf(
                aFix(latitude = 52.0, longitude = 5.0, time = Instant.parse("2026-01-01T10:00:00Z")),
                aFix(latitude = 52.0, longitude = 5.0, time = Instant.parse("2026-01-01T10:01:00Z")),
            ),
        )

        assertEquals(CameraTarget.Single(GeoPoint(52.0, 5.0)), features.camera)
    }

    @Test
    fun fixesUnder100MetresApartGetAStreetLevelCameraOnTheirMiddleInsteadOfAnExtremeFit() {
        val features = featuresOf(
            listOf(
                aFix(latitude = 52.0000, longitude = 5.0000, time = Instant.parse("2026-01-01T10:00:00Z")),
                aFix(latitude = 52.0009765625, longitude = 5.0009765625, time = Instant.parse("2026-01-01T10:01:00Z")),
            ),
        )

        assertEquals(CameraTarget.Single(GeoPoint(52.00048828125, 5.00048828125)), features.camera)
    }

    @Test
    fun fixesAboutAKilometreApartAreStillFitted() {
        val features = featuresOf(
            listOf(
                aFix(latitude = 52.00, longitude = 5.00, time = Instant.parse("2026-01-01T10:00:00Z")),
                aFix(latitude = 52.01, longitude = 5.01, time = Instant.parse("2026-01-01T10:01:00Z")),
            ),
        )

        assertEquals(CameraTarget.Fit(south = 52.00, west = 5.00, north = 52.01, east = 5.01), features.camera)
    }

    @Test
    fun eachFixGetsTheEstimateThatBelongsToItOrNone() {
        val estimate = ActivityEstimate(Instant.parse("2026-01-01T10:00:30Z"), mapOf(ActivityType.WALKING to 80))
        val later = ActivityEstimate(Instant.parse("2026-01-01T10:02:00Z"), mapOf(ActivityType.STILL to 90))

        val points = featuresOf(
            listOf(aFix(time = Instant.parse("2026-01-01T10:01:00Z")), aFix(time = Instant.parse("2026-01-01T10:05:00Z"))),
            listOf(later, estimate),
        ).points

        assertEquals(listOf<ActivityEstimate?>(estimate, null), points.map { it.activity })
    }

    @Test
    fun aFixWithoutAMatchingEstimateHasNone() {
        val tooOld = ActivityEstimate(Instant.parse("2026-01-01T09:00:00Z"), mapOf(ActivityType.STILL to 90))

        val points = featuresOf(listOf(aFix(time = Instant.parse("2026-01-01T10:00:00Z"))), listOf(tooOld)).points

        assertNull(points.single().activity)
    }

    @Test
    fun eachPointGetsTheClassOfItsEstimateOrUnknown() {
        val estimate = ActivityEstimate(
            Instant.parse("2026-01-01T10:00:30Z"),
            mapOf(ActivityType.WALKING to 40, ActivityType.RUNNING to 30, ActivityType.STILL to 45),
        )

        val points = featuresOf(
            listOf(aFix(time = Instant.parse("2026-01-01T10:01:00Z")), aFix(time = Instant.parse("2026-01-01T10:05:00Z"))),
            listOf(estimate),
        ).points

        assertEquals(listOf(ActivityClass.ON_FOOT, ActivityClass.UNKNOWN), points.map { it.activityClass })
    }

    private fun periodClass(vararg estimates: ActivityEstimate) =
        buildMapFeatures(listOf(stationary), estimates.toList(), Duration.ofMinutes(30), testDetection.maxGap).points.single().activityClass

    @Test
    fun aStationaryPointIsColouredByTheClassOfItsWholePeriodNotItsFirstEstimate() {
        val stray = ActivityEstimate(Instant.parse("2026-01-01T10:00:00Z"), mapOf(ActivityType.TILTING to 90))
        val still = ActivityEstimate(Instant.parse("2026-01-01T10:01:00Z"), mapOf(ActivityType.STILL to 90))

        assertEquals(ActivityClass.STILL, periodClass(stray, still))
    }

    @Test
    fun aStationaryPointWithoutEstimateCoverageIsUnknown() {
        val before = ActivityEstimate(Instant.parse("2026-01-01T08:00:00Z"), mapOf(ActivityType.STILL to 90))

        assertEquals(ActivityClass.UNKNOWN, periodClass(before))
    }

    private fun at(time: String, vararg confidences: Pair<ActivityType, Int>) = ActivityEstimate(Instant.parse("2026-01-01T$time:00Z"), mapOf(*confidences))

    @Test
    fun aStopOfStillAndUnknownEstimatesIsStillBecauseUnknownNeverVotes() {
        // Unknown for 20 minutes, Still for the last 10.
        assertEquals(ActivityClass.STILL, periodClass(at("10:00", ActivityType.TILTING to 90), at("10:20", ActivityType.STILL to 90)))
    }

    @Test
    fun aStopOfUnknownEstimatesOnlyIsUnknown() {
        assertEquals(ActivityClass.UNKNOWN, periodClass(at("10:00", ActivityType.TILTING to 90), at("10:20", ActivityType.UNKNOWN to 90)))
    }

    @Test
    fun oneWalkingEstimateAmongUnknownOnesMakesTheStopOnFoot() {
        val estimates = arrayOf(at("10:00", ActivityType.TILTING to 90), at("10:25", ActivityType.WALKING to 90), at("10:27", ActivityType.TILTING to 90))

        assertEquals(ActivityClass.ON_FOOT, periodClass(*estimates))
    }

    @Test
    fun equalTimeInTwoClassesFollowsTheTieOrder() {
        // Still first, then Vehicle, 15 minutes each: Vehicle wins the tie.
        assertEquals(ActivityClass.VEHICLE, periodClass(at("10:00", ActivityType.STILL to 90), at("10:15", ActivityType.IN_VEHICLE to 90)))
    }

    @Test
    fun theMajorityOfAStopIsByTimeNotByCountOfEstimates() {
        // One Walking estimate worth 60 s against three Still estimates worth 10 s each.
        val estimates = arrayOf(
            at("10:00", ActivityType.WALKING to 90),
            at("10:01", ActivityType.STILL to 90),
            ActivityEstimate(Instant.parse("2026-01-01T10:01:10Z"), mapOf(ActivityType.STILL to 90)),
            ActivityEstimate(Instant.parse("2026-01-01T10:01:20Z"), mapOf(ActivityType.STILL to 90)),
            ActivityEstimate(Instant.parse("2026-01-01T10:01:30Z"), mapOf(ActivityType.TILTING to 90)),
        )

        val features = buildMapFeatures(listOf(stationary), estimates.toList(), Duration.ofSeconds(60), testDetection.maxGap)

        assertEquals(ActivityClass.ON_FOOT, features.points.single().activityClass)
    }

    private val walk = TrackMove(Instant.parse("2026-01-01T10:00:00Z"), Instant.parse("2026-01-01T10:02:00Z"), 0.0, 80.0)

    private fun walking(time: String, latitude: Double) =
        TrackPoint.Single(aFix(latitude = latitude, time = Instant.parse("2026-01-01T$time:00Z")), walk)

    private fun moveFeatures(vararg estimates: ActivityEstimate, extra: List<TrackPoint> = emptyList()) = buildMapFeatures(
        listOf(walking("10:00", 52.0), walking("10:01", 52.001), walking("10:02", 52.002)) + extra,
        estimates.toList(), testDetection.estimateMaxAge, testDetection.maxGap,
    )

    @Test
    fun theLocsAndPiecesOfAMoveAreDrawnInTheClassThatOccursMostOverItsSpan() {
        // Still for all but the last half minute: the Move is Still, even the loc whose own estimate says On foot.
        val features = moveFeatures(at("10:00", ActivityType.STILL to 90), ActivityEstimate(Instant.parse("2026-01-01T10:01:30Z"), mapOf(ActivityType.WALKING to 90)))

        assertEquals(List(3) { ActivityClass.STILL }, features.points.map { it.activityClass })
        assertEquals(List(2) { ActivityClass.STILL }, features.line.map { it.activityClass })
        assertEquals(listOf(walk, walk), features.line.map { it.move })
        assertEquals(ActivityType.WALKING, features.points.last().activity?.mostLikely()?.first)
    }

    @Test
    fun aMoveWithOnlyUnknownEstimatesIsUnknown() {
        val features = moveFeatures(at("10:00", ActivityType.TILTING to 90), at("10:01", ActivityType.UNKNOWN to 90))

        assertEquals(List(3) { ActivityClass.UNKNOWN }, features.points.map { it.activityClass })
        assertEquals(List(2) { ActivityClass.UNKNOWN }, features.line.map { it.activityClass })
    }

    @Test
    fun aLoneLocWithinAMoveKeepsItsOwnClassWhileThePiecesAroundItAreTheMoves() {
        val lone = TrackPoint.Single(aFix(latitude = 52.0015, time = Instant.parse("2026-01-01T10:01:30Z")))

        val features = moveFeatures(at("10:00", ActivityType.WALKING to 90), ActivityEstimate(Instant.parse("2026-01-01T10:01:30Z"), mapOf(ActivityType.STILL to 90)), extra = listOf(lone))

        assertEquals(listOf(ActivityClass.ON_FOOT, ActivityClass.ON_FOOT, ActivityClass.STILL, ActivityClass.ON_FOOT), features.points.map { it.activityClass })
        assertEquals(List(3) { ActivityClass.ON_FOOT }, features.line.map { it.activityClass })
    }

    @Test
    fun aPieceLeavingAMoveIsNotPartOfIt() {
        val features = moveFeatures(at("10:00", ActivityType.WALKING to 90), extra = listOf(single("10:03", latitude = 52.01)))

        assertNull(features.line.last().move)
    }

    private fun single(time: String, latitude: Double = 52.0) =
        TrackPoint.Single(aFix(latitude = latitude, time = Instant.parse("2026-01-01T$time:00Z")))

    private fun pieceClasses(points: List<TrackPoint>, vararg estimates: ActivityEstimate) =
        buildMapFeatures(points, estimates.toList(), testDetection.estimateMaxAge, testDetection.maxGap).line.map { it.activityClass }

    @Test
    fun aLinePieceTakesTheClassOfTheTimeBetweenThePreviousPointsEndAndTheNextPointsStart() {
        // The stop ends at 10:30, the next fix is at 10:32: Vehicle covers 1:50 of the 2 minutes,.
        val classes = pieceClasses(
            listOf(stationary, single("10:32")),
            at("10:00", ActivityType.STILL to 90),
            ActivityEstimate(Instant.parse("2026-01-01T10:30:10Z"), mapOf(ActivityType.IN_VEHICLE to 90)),
        )

        assertEquals(listOf(ActivityClass.VEHICLE), classes)
    }

    @Test
    fun anUnknownEstimateInAPieceNeverVotes() {
        val classes = pieceClasses(
            listOf(single("10:00"), single("10:02", latitude = 52.1)),
            at("10:00", ActivityType.TILTING to 90),
            ActivityEstimate(Instant.parse("2026-01-01T10:01:30Z"), mapOf(ActivityType.WALKING to 90)),
        )

        assertEquals(listOf(ActivityClass.ON_FOOT), classes)
    }

    @Test
    fun aPieceWithoutAnyEstimateInItIsUnknown() {
        assertEquals(listOf(ActivityClass.UNKNOWN), pieceClasses(listOf(single("10:00"), single("10:02", latitude = 52.1))))
    }

    @Test
    fun aPieceAcrossMoreThanTheMaxGapIsUnknownWhateverTheEstimatesSay() {
        val vehicle = (0..6).map { at("10:0$it", ActivityType.IN_VEHICLE to 90) }.toTypedArray()

        // 6 minutes between the points, the max gap is 5.
        assertEquals(listOf(ActivityClass.UNKNOWN), pieceClasses(listOf(single("10:00"), single("10:06", latitude = 52.1)), *vehicle))
    }

    @Test
    fun aPieceAcrossExactlyTheMaxGapIsStillColoured() {
        val vehicle = (0..5).map { at("10:0$it", ActivityType.IN_VEHICLE to 90) }.toTypedArray()

        assertEquals(listOf(ActivityClass.VEHICLE), pieceClasses(listOf(single("10:00"), single("10:05", latitude = 52.1)), *vehicle))
    }

    @Test
    fun aPieceWhoseIntervalIsEmptyTakesTheClassOfTheEstimateMatchedToTheNextPoint() {
        // The stop ends at 10:30 but the next fix is already at 10:29: no time between them.
        val classes = pieceClasses(listOf(stationary, single("10:29")), at("10:28", ActivityType.ON_BICYCLE to 90))

        assertEquals(listOf(ActivityClass.BICYCLE), classes)
    }

    @Test
    fun anEmptyIntervalWithoutAMatchedEstimateIsUnknown() {
        assertEquals(listOf(ActivityClass.UNKNOWN), pieceClasses(listOf(stationary, single("10:29"))))
    }

    @Test
    fun aMatchedUnknownEstimateOnAnEmptyIntervalIsUnknown() {
        assertEquals(listOf(ActivityClass.UNKNOWN), pieceClasses(listOf(stationary, single("10:29")), at("10:28", ActivityType.TILTING to 90)))
    }

    @Test
    fun thereIsOnePieceLessThanThereArePointsAndEachJoinsSuccessivePoints() {
        val features = buildMapFeatures(
            listOf(single("10:00", 1.0), single("10:01", 2.0), single("10:02", 3.0)),
            emptyList(),
            testDetection.estimateMaxAge,
            testDetection.maxGap,
        )

        assertEquals(
            listOf(GeoPoint(1.0, 5.0) to GeoPoint(2.0, 5.0), GeoPoint(2.0, 5.0) to GeoPoint(3.0, 5.0)),
            features.line.map { it.from to it.to },
        )
    }

    @Test
    fun theClassOfALoneFixIsItsOwnMatchedEstimateNotTheClassOfTheLinePieces() {
        val features = buildMapFeatures(
            listOf(single("10:00"), single("10:01", 52.1), single("10:02", 52.2)),
            listOf(at("10:00", ActivityType.IN_VEHICLE to 90), at("10:01", ActivityType.STILL to 90)),
            testDetection.estimateMaxAge,
            testDetection.maxGap,
        )

        assertEquals(listOf(ActivityClass.VEHICLE, ActivityClass.STILL, ActivityClass.STILL), features.points.map { it.activityClass })
    }

    private val stationary = TrackPoint.Stationary(
        latitude = 52.0,
        longitude = 5.0,
        time = Instant.parse("2026-01-01T10:00:00Z"),
        endTime = Instant.parse("2026-01-01T10:30:00Z"),
        fixCount = 31,
        accuracyMeters = 6f,
    )

    @Test
    fun aStationaryPointBecomesOnePointWithItsPeriodAndTheStartTime() {
        val point = buildMapFeatures(listOf(stationary), estimateMaxAge = testDetection.estimateMaxAge, maxGap = testDetection.maxGap).points.single()

        assertEquals(
            FixPoint(
                GeoPoint(52.0, 5.0),
                Instant.parse("2026-01-01T10:00:00Z"),
                6f,
                period = StationaryPeriod(Instant.parse("2026-01-01T10:30:00Z"), 31),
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
        val later = TrackPoint.Single(aFix(latitude = 53.0, longitude = 6.0, time = Instant.parse("2026-01-01T11:00:00Z")))

        val features = buildMapFeatures(listOf(later, stationary), estimateMaxAge = testDetection.estimateMaxAge, maxGap = testDetection.maxGap)

        assertEquals(listOf(GeoPoint(52.0, 5.0), GeoPoint(53.0, 6.0)), features.line.map { it.from } + features.line.last().to)
        assertEquals(CameraTarget.Fit(south = 52.0, west = 5.0, north = 53.0, east = 6.0), features.camera)
    }

    @Test
    fun buildingTheFeaturesCanBeCancelled() {
        val points = listOf(com.bagelorb.dudepark.domain.detection.TrackPoint.Single(aFix()))

        org.junit.Assert.assertThrows(java.util.concurrent.CancellationException::class.java) {
            buildMapFeatures(points, estimateMaxAge = java.time.Duration.ofMinutes(2), maxGap = java.time.Duration.ofMinutes(5)) {
                throw java.util.concurrent.CancellationException()
            }
        }
    }
}

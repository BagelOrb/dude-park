package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.testDetection
import com.bagelorb.dudepark.domain.detection.TrackPoint
import java.time.Instant
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class AccuracyCircleTest {
    private fun haversineMeters(a: GeoPoint, b: GeoPoint): Double {
        val lat1 = Math.toRadians(a.latitude)
        val lat2 = Math.toRadians(b.latitude)
        val dLat = lat2 - lat1
        val dLon = Math.toRadians(b.longitude - a.longitude)
        val h = sin(dLat / 2) * sin(dLat / 2) + cos(lat1) * cos(lat2) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * 6_371_008.8 * asin(sqrt(h))
    }

    @Test
    fun theRingIsClosedAndHasPointsPlusOneCoordinates() {
        val ring = accuracyCircle(GeoPoint(52.0, 5.0), 30.0, points = 64)

        assertEquals(65, ring.size)
        assertEquals(ring.first(), ring.last())
        assertEquals(33, accuracyCircle(GeoPoint(52.0, 5.0), 30.0, points = 32).size)
    }

    @Test
    fun everyPointLiesAtTheRadiusFromTheCentre() {
        val centre = GeoPoint(52.37, 4.89)
        for (radius in listOf(5.0, 50.0, 2_000.0)) {
            accuracyCircle(centre, radius).forEach {
                assertEquals(radius, haversineMeters(centre, it), radius * 0.005)
            }
        }
    }

    @Test
    fun atHighLatitudeTheLongitudeSpreadIsAboutTwiceTheLatitudeSpread() {
        val ring = accuracyCircle(GeoPoint(60.0, 10.0), 1_000.0)

        val latSpread = ring.maxOf { it.latitude } - ring.minOf { it.latitude }
        val lonSpread = ring.maxOf { it.longitude } - ring.minOf { it.longitude }
        assertEquals(2.0, lonSpread / latSpread, 0.05)
    }

    @Test
    fun missingOrZeroAccuracyGivesNoCircle() {
        val features = buildMapFeatures(
            listOf(
                aLoc(accuracyMeters = null, time = Instant.parse("2026-01-01T10:00:00Z")),
                aLoc(accuracyMeters = 0f, time = Instant.parse("2026-01-01T10:01:00Z")),
            ).map { TrackPoint.Single(it) },
            estimateMaxAge = testDetection.estimateMaxAge,
            maxGap = testDetection.maxGap,
        )

        assertTrue(features.circles.isEmpty())
    }

    @Test
    fun featuresHaveOneCirclePerLocWithAccuracyAndTheCameraIgnoresThem() {
        val features = buildMapFeatures(
            listOf(
                aLoc(latitude = 52.0, longitude = 5.0, accuracyMeters = 10f, time = Instant.parse("2026-01-01T10:00:00Z")),
                aLoc(latitude = 52.0, longitude = 5.0, accuracyMeters = null, time = Instant.parse("2026-01-01T10:01:00Z")),
                aLoc(latitude = 52.0, longitude = 5.0, accuracyMeters = 20f, time = Instant.parse("2026-01-01T10:02:00Z")),
            ).map { TrackPoint.Single(it) },
            estimateMaxAge = testDetection.estimateMaxAge,
            maxGap = testDetection.maxGap,
        )

        assertEquals(2, features.circles.size)
        assertEquals(65, features.circles.first().size)
        assertEquals(CameraTarget.Single(GeoPoint(52.0, 5.0)), features.camera)
    }
}

package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.testing.aFix
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MapFeaturesTest {
    @Test
    fun noFixesGiveNoFeaturesAndTheDefaultCamera() {
        val features = buildMapFeatures(emptyList())

        assertTrue(features.points.isEmpty())
        assertTrue(features.line.isEmpty())
        assertEquals(CameraTarget.Default, features.camera)
    }

    @Test
    fun oneFixGivesOnePointNoLineAndACameraOnThatPoint() {
        val features = buildMapFeatures(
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
        val features = buildMapFeatures(
            listOf(
                aFix(latitude = 52.0, longitude = 5.0, time = Instant.parse("2026-01-01T10:00:00Z")),
                aFix(latitude = 52.5, longitude = 4.0, time = Instant.parse("2026-01-01T10:01:00Z")),
                aFix(latitude = 51.0, longitude = 6.0, time = Instant.parse("2026-01-01T10:02:00Z")),
            ),
        )

        assertEquals(3, features.points.size)
        assertEquals(listOf(GeoPoint(52.0, 5.0), GeoPoint(52.5, 4.0), GeoPoint(51.0, 6.0)), features.line)
    }

    @Test
    fun unorderedFixesAreSortedByTimeInPointsAndLine() {
        val features = buildMapFeatures(
            listOf(
                aFix(latitude = 3.0, time = Instant.parse("2026-01-01T10:02:00Z")),
                aFix(latitude = 1.0, time = Instant.parse("2026-01-01T10:00:00Z")),
                aFix(latitude = 2.0, time = Instant.parse("2026-01-01T10:01:00Z")),
            ),
        )

        assertEquals(listOf(1.0, 2.0, 3.0), features.points.map { it.position.latitude })
        assertEquals(listOf(1.0, 2.0, 3.0), features.line.map { it.latitude })
    }

    @Test
    fun theCameraFitsTheBoundingBoxOfAllFixes() {
        val features = buildMapFeatures(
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
        val features = buildMapFeatures(listOf(aFix(accuracyMeters = null)))

        assertEquals(null, features.points.single().accuracyMeters)
    }

    @Test
    fun fixesAtTheSamePlaceStillGiveASinglePointCamera() {
        val features = buildMapFeatures(
            listOf(
                aFix(latitude = 52.0, longitude = 5.0, time = Instant.parse("2026-01-01T10:00:00Z")),
                aFix(latitude = 52.0, longitude = 5.0, time = Instant.parse("2026-01-01T10:01:00Z")),
            ),
        )

        assertEquals(CameraTarget.Single(GeoPoint(52.0, 5.0)), features.camera)
    }
}

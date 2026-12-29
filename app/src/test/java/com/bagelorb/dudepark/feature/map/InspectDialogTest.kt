package com.bagelorb.dudepark.feature.map

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.LocExtra
import com.bagelorb.dudepark.core.testing.ComposeHost
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.analysedTrackOf
import com.bagelorb.dudepark.domain.detection.TrackPoint
import java.time.Duration
import java.time.Instant
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowDialog

/** The lines of the loc inspector. */
@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Screen::class)
class InspectDialogTest {
    private val zone = TimeZone.getDefault()
    private val time = Instant.parse("2026-03-10T15:00:00Z")

    @Before
    fun inUtc() = TimeZone.setDefault(TimeZone.getTimeZone("UTC"))

    @After
    fun restoreZone() = TimeZone.setDefault(zone)

    private fun lines(inspection: LocInspection): List<String> {
        val host = ComposeHost { MaterialTheme { InspectDialog(inspection, onClose = {}) } }
        val dialog = requireNotNull(ShadowDialog.getLatestDialog().window).decorView
        return host.nodes(dialog).flatMap { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } }
    }

    @Test
    fun everyValueHasItsLine() {
        val loc = aLoc(time = time).copy(
            latitude = 52.1234567, longitude = 5.5, accuracyMeters = 12.5f, altitudeMeters = 3.25,
            speedMetersPerSecond = 1.5f, bearingDegrees = 90.4f, provider = "fused",
        )
        val estimate = ActivityEstimate(time, mapOf(ActivityType.STILL to 10, ActivityType.WALKING to 80))

        val lines = lines(LocInspection(loc, estimate, Duration.ofSeconds(7), 10.25, Duration.ofSeconds(60), 3.0, Duration.ofSeconds(30)))

        assertEquals(
            listOf(
                "Inspect",
                "Time: 2026-03-10 15:00:00",
                "Position: 52.123457, 5.500000",
                "Accuracy: 12.5 m",
                "Altitude: 3.3 m",
                "Speed: 1.5 m/s",
                "Bearing: 90°",
                "Provider: fused",
                "Activity estimate: WALKING 80 %, STILL 10 %",
                "Estimate age: 7 s",
                "Previous loc: 10.3 m, 60 s",
                "Next loc: 3.0 m, 30 s",
                "Close",
            ),
            lines,
        )
    }

    @Test
    fun theAccuracyOfTheSpeedIsBesideIt() {
        val loc = aLoc(time = time).copy(speedMetersPerSecond = 1.5f, extra = LocExtra(0.44f))

        val lines = lines(LocInspection(loc, null, null, null, null, null, null))

        assertTrue(lines.toString(), "Speed: 1.5 m/s (± 0.4 m/s)" in lines)
    }

    @Test
    fun missingValuesAreADashAndTheEstimateAgeIsLeftOut() {
        val loc = aLoc(time = time).copy(
            latitude = 1.0, longitude = 2.0, accuracyMeters = null, altitudeMeters = null,
            speedMetersPerSecond = null, bearingDegrees = null, provider = "gps",
        )

        val lines = lines(LocInspection(loc, null, null, null, null, 4.0, null))

        assertEquals(
            listOf(
                "Inspect",
                "Time: 2026-03-10 15:00:00",
                "Position: 1.000000, 2.000000",
                "Accuracy: —",
                "Altitude: —",
                "Speed: —",
                "Bearing: —",
                "Provider: gps",
                "Activity estimate: —",
                "Previous loc: —",
                "Next loc: —",
                "Close",
            ),
            lines,
        )
    }

    @Test
    fun theClassThePeriodAndTheSharesOfEachKindOfEvidenceHaveTheirLines() {
        val track = analysedTrackOf(listOf(TrackPoint.Single(aLoc(time = time)), TrackPoint.Single(aLoc(time = time.plusSeconds(60)))))
        val activity = LocActivity(ActivityClass.STILL, track.periods.single(), track.evidenceOf(0))

        val lines = lines(LocInspection(aLoc(time = time), null, null, null, null, null, null, activity))

        val period = lines.single { it.startsWith("Activity period: Still, ") }
        assertTrue(period, "3:00:00" in period && "3:01:00" in period)
        assertTrue("Class: Still" in lines)
        assertTrue(lines.single { it.startsWith("By the way to and from it: ") }.contains("Still "))
        assertTrue(lines.none { it.startsWith("By its speed") || it.startsWith("By Google") })
    }

    @Test
    fun anEstimateOfOnlyTiltingAndUnknownHasNoLine() {
        val estimate = ActivityEstimate(time, mapOf(ActivityType.TILTING to 90, ActivityType.UNKNOWN to 10))

        val lines = lines(LocInspection(aLoc(time = time), estimate, Duration.ofSeconds(7), null, null, null, null))

        assertTrue(lines.toString(), lines.none { it.startsWith("Activity estimate") || it.startsWith("Estimate age") })
    }
}

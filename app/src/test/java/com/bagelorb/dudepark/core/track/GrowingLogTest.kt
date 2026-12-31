package com.bagelorb.dudepark.core.track

import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.settings.Settings
import com.bagelorb.dudepark.core.testing.SimulatedLog
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testSettingsSpec
import com.bagelorb.dudepark.domain.detection.FittedBlocks
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

/** While tracking, the track made with the blocks kept from the run before is exactly the one made from nothing. */
@Category(TestKind.Simulation::class)
class GrowingLogTest {
    private val tuning = tuningOf(Settings.defaults(testSettingsSpec))

    @Test
    fun keepingTheBlocksChangesNothingInTheTrack() {
        val log = SimulatedLog()
        val blocks = FittedBlocks()
        var previous: AnalysedTrack? = null

        fun step() {
            val now = TrackLog(null, TimeFilter.All, TimeWindow(null, null), log.locs.toList(), log.estimates.toList())
            val kept = analyseTrack(now, tuning, previous, blocks)
            val fresh = analyseTrack(now, tuning)
            assertEquals(fresh.points, kept.points)
            assertEquals(fresh.pieces, kept.pieces)
            assertEquals(fresh.periods, kept.periods)
            previous = kept
        }

        // The night's gap lies between two stays at one spot, so they are bridged into one period.
        log.drive(20).stay(120).unrecorded(60).stay(60).walk(10).stay(40).unrecorded(30, eastMeters = 9000.0)
        step()
        repeat(15) {
            log.drive(1)
            step()
        }
        log.go(1, eastPerMinute = 90_000.0, type = null) // a jump, which is only dropped once the locs after it are back
        step()
        log.go(1, eastPerMinute = -90_000.0, type = null)
        step()
        repeat(15) {
            log.stay(1)
            step()
        }
        log.unrecorded(20).stay(5)
        step()
    }
}

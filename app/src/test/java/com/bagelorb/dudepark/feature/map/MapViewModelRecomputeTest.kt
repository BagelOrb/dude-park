package com.bagelorb.dudepark.feature.map

import androidx.lifecycle.viewModelScope
import app.cash.turbine.test
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeLabelActions
import com.bagelorb.dudepark.core.testing.FakeLocationFixRepository
import com.bagelorb.dudepark.core.testing.aFix
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import com.bagelorb.dudepark.domain.detection.RHO_GRID
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** A setting changed while the detection runs cancels that run. */
@OptIn(ExperimentalCoroutinesApi::class)
class MapViewModelRecomputeTest {
    private val clock = Clock.fixed(Instant.parse("2026-01-01T12:00:00Z"), ZoneOffset.UTC)

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun aNewerSettingCancelsTheRunningRecompute() = runTest {
        val fixes = FakeLocationFixRepository()
        repeat(3) { fixes.save(aFix(latitude = 52.0 + it, time = Instant.parse("2026-01-01T10:00:00Z").plusSeconds(60L * it))) }
        val running = CountDownLatch(1)
        val changed = CountDownLatch(1)
        val checks = AtomicInteger()
        val sources = MapSources(actions = FakeLabelActions(), onCheckpoint = {
            if (checks.incrementAndGet() == 1) {
                running.countDown()
                changed.await(5, TimeUnit.SECONDS)
            }
        })
        val vm = MapViewModel(fixes, FakeActivityEstimateRepository(), testSettingsRepository(), clock, sources)

        vm.uiState.test {
            awaitItem() // the empty initial state
            assertTrue(running.await(5, TimeUnit.SECONDS))
            vm.setMergeStationary(false)
            changed.countDown()

            assertFalse(awaitItem().filters.mergeStationary)
            vm.viewModelScope.cancel() // nothing may resume on the main dispatcher after it is reset
        }
        // The first run stopped inside the segmentation, where each value of ρ checks once (they run in parallel); the second run has no
        // merging and looked at each of the 3 locs twice (track and features).
        assertTrue("${checks.get()} checks", checks.get() in (1 + 6)..(RHO_GRID.size + 6))
    }
}

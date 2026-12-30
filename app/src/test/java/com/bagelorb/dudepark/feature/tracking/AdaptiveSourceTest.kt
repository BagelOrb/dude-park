package com.bagelorb.dudepark.feature.tracking

import com.bagelorb.dudepark.core.location.LocPoller
import com.bagelorb.dudepark.core.location.Poll
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeLocationSource
import com.bagelorb.dudepark.core.testing.SimulatedLog
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.Logic::class)
class AdaptiveSourceTest {
    private val start = Instant.parse("2026-01-01T10:00:00Z")
    private val estimates = FakeActivityEstimateRepository()
    private val isVisible = MutableStateFlow(false)
    private val stream = MutableSharedFlow<Loc>(extraBufferCapacity = 64)
    private val polls = mutableListOf<Poll>()
    private val received = mutableListOf<Loc>()
    private val poller = object : LocPoller {
        override fun locs(poll: Poll): Flow<Loc> {
            polls += poll
            return stream
        }
    }

    private fun recording(overrides: Map<String, Any?> = emptyMap(), block: suspend TestScope.() -> Unit) = runTest {
        val source = AdaptiveSource(FakeLocationSource(), poller, estimates, testSettingsRepository(overrides = overrides), isVisible)
        val job = launch { source.locs(60_000).collect { received += it } }
        runCurrent()
        block()
        job.cancel()
    }

    private suspend fun TestScope.fast(minutes: IntRange) = minutes.forEach {
        stream.emit(aLoc(longitude = SimulatedLog.longitudeOf(it * 1_800.0), time = start + Duration.ofMinutes(it.toLong())))
        runCurrent()
    }

    @Test
    fun itAsksLessOftenInFastTravelAndAtOnceWhenTheEstimatesChange() = recording {
        fast(0..3)
        assertEquals(listOf(60_000L, 120_000L), polls.map { it.intervalMillis })
        estimates.save(ActivityEstimate(start + Duration.ofMinutes(4), mapOf(ActivityType.ON_FOOT to 90)))
        runCurrent()

        assertEquals(Poll(60_000), polls.last())
        assertEquals(3, polls.size)
    }

    @Test
    fun aLocThatIsGivenAgainAfterAskingAnewIsLeftOut() = recording {
        fast(0..2)
        fast(2..3)

        assertEquals(4, received.size)
    }

    // Play services may begin a request with a loc it already has; the log is in order.
    @Test
    fun aLocFromBeforeTheLastOneIsLeftOutUnlessTheClockWasSetBack() = recording {
        fast(5..6)
        fast(5..5)
        assertEquals(2, received.size)
        fast(0..0)

        assertEquals(3, received.size)
    }

    @Test
    fun aLocWithoutGpsThatIsTooCoarseIsNotRecordedAndGpsIsAskedAtOnce() = recording {
        (0..8).forEach {
            val time = start + Duration.ofMinutes(it.toLong())
            estimates.save(ActivityEstimate(time, mapOf(ActivityType.UNKNOWN to 40)))
            runCurrent()
            stream.emit(aLoc(accuracyMeters = if (it == 8) 1_200f else 5f, time = time))
            runCurrent()
        }

        assertEquals(8, received.size)
        assertEquals(listOf(true, false, true), polls.map { it.needsGps })
        assertEquals(Poll(60_000), polls.last())
    }

    @Test
    fun whileTheAppIsVisibleItAsksAsOftenAsItWasTold() = recording {
        fast(0..2)
        isVisible.value = true
        runCurrent()
        assertEquals(Poll(60_000), polls.last())
        fast(3..4)
        assertEquals(3, polls.size)
        isVisible.value = false
        runCurrent()

        assertEquals(120_000L, polls.last().intervalMillis)
    }

    @Test
    fun aSparseIntervalUpToTheNormalOneTurnsItOff() = recording(mapOf(SettingKeys.SPARSE_INTERVAL_SECONDS.name to 60)) {
        fast(0..9)

        assertEquals(listOf(Poll(60_000)), polls)
    }
}

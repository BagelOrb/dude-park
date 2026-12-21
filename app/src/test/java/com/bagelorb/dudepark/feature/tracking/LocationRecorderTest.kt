package com.bagelorb.dudepark.feature.tracking

import com.bagelorb.dudepark.core.testing.FakeLocationFixRepository
import com.bagelorb.dudepark.core.testing.FakeLocationSource
import com.bagelorb.dudepark.core.testing.aFix
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LocationRecorderTest {
    private val source = FakeLocationSource()
    private val repository = FakeLocationFixRepository()
    private val trackingState = TrackingState()
    private val recorder = LocationRecorder(source, repository, trackingState)

    @Test
    fun everyEmittedFixIsSavedInOrder() = runTest {
        val job = launch { recorder.run() }
        runCurrent()
        val first = aFix(latitude = 1.0, time = Instant.parse("2026-01-01T10:00:00Z"))
        val second = aFix(latitude = 2.0, time = Instant.parse("2026-01-01T10:01:00Z"))
        source.emitFix(first)
        source.emitFix(second)
        runCurrent()

        assertEquals(listOf(first, second), repository.saved)
        job.cancel()
    }

    @Test
    fun fixesAreRequestedEverySixtySeconds() = runTest {
        val job = launch { recorder.run() }
        runCurrent()

        assertEquals(listOf(60_000L), source.requestedIntervals)
        job.cancel()
    }

    @Test
    fun cancellingStopsListeningAndSavingFixes() = runTest {
        val job = launch { recorder.run() }
        runCurrent()
        assertEquals(1, source.activeFixCollectors)
        job.cancel()
        runCurrent()
        source.emitFix(aFix())
        runCurrent()

        assertEquals(0, source.activeFixCollectors)
        assertTrue(repository.saved.isEmpty())
    }

    @Test
    fun trackingIsOnOnlyWhileTheRecorderRuns() = runTest {
        assertFalse(trackingState.isTracking.value)
        val job = launch { recorder.run() }
        runCurrent()
        assertTrue(trackingState.isTracking.value)
        job.cancel()
        runCurrent()

        assertFalse(trackingState.isTracking.value)
    }

    @Test
    fun trackingIsOffAgainWhenTheSourceFails() = runTest {
        val failing = object : com.bagelorb.dudepark.core.location.LocationSource by source {
            override fun fixes(intervalMillis: Long) = kotlinx.coroutines.flow.flow<com.bagelorb.dudepark.core.model.LocationFix> {
                throw SecurityException("permission revoked")
            }
        }
        val result = runCatching { LocationRecorder(failing, repository, trackingState).run() }

        assertTrue(result.exceptionOrNull() is SecurityException)
        assertFalse(trackingState.isTracking.value)
    }
}

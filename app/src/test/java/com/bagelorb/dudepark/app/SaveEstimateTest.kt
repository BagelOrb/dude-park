package com.bagelorb.dudepark.app

import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.TestKind
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

/** What the receiver does with an estimate. */
@Category(TestKind.Logic::class)
class SaveEstimateTest {
    private val estimate = ActivityEstimate(Instant.parse("2026-12-21T10:00:00Z"), emptyMap())
    private val failures = mutableListOf<Exception>()

    private fun failingWith(error: Exception) = object : ActivityEstimateRepository by FakeActivityEstimateRepository() {
        override suspend fun save(estimate: ActivityEstimate) = throw error
    }

    @Test
    fun aFailureToStoreIsReportedNotThrown() = runTest {
        val error = IllegalStateException("database closed")

        saveEstimate(failingWith(error), estimate) { failures += it }

        assertSame(error, failures.single())
    }

    @Test
    fun cancellationIsNotSwallowed() = runTest {
        val thrown = runCatching { saveEstimate(failingWith(CancellationException()), estimate) { failures += it } }.exceptionOrNull()

        assertTrue(thrown is CancellationException)
        assertTrue(failures.isEmpty())
    }
}

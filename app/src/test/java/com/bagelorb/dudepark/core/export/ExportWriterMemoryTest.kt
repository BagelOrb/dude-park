package com.bagelorb.dudepark.core.export

import com.bagelorb.dudepark.core.data.LocationFixRepository
import com.bagelorb.dudepark.core.model.LocationFix
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeLabelRepository
import com.bagelorb.dudepark.core.testing.FakeParkingMarkRepository
import com.bagelorb.dudepark.core.testing.anExportHeader
import com.bagelorb.dudepark.core.testing.exportTestSettings
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * "Streams" means: the writer asks for the next chunk only after it has written the previous one, so it never holds more than one
 * chunk. The test counts rows (delivered minus written), not heap size.
 */
class ExportWriterMemoryTest {
    /** A log of [total] fixes made up on demand (nothing is stored), that counts how many rows are held by the reader at a time. */
    private class GeneratedFixes(private val total: Int, private val written: () -> Int) : LocationFixRepository {
        var delivered = 0
            private set
        var largestChunk = 0
            private set
        val heldWhenAskedForTheNextChunk = mutableListOf<Int>()

        override suspend fun readInChunks(window: TimeWindow, chunkSize: Int, consume: suspend (List<LocationFix>) -> Unit) {
            while (delivered < total) {
                heldWhenAskedForTheNextChunk += delivered - written()
                val size = minOf(chunkSize, total - delivered)
                val chunk = List(size) { aFixAt(delivered + it) }
                delivered += size
                largestChunk = maxOf(largestChunk, size)
                consume(chunk)
            }
        }

        private fun aFixAt(index: Int) = LocationFix(
            latitude = 52.0 + index * 1e-6, longitude = 5.0, accuracyMeters = 5f, altitudeMeters = null,
            speedMetersPerSecond = null, bearingDegrees = null, time = Instant.ofEpochSecond(1_700_000_000L + index), provider = "gps",
        )

        override suspend fun count(window: TimeWindow) = total

        override suspend fun save(fix: LocationFix) = throw UnsupportedOperationException()

        override fun observeAll(): Flow<List<LocationFix>> = emptyFlow()

        override fun observeBetween(window: TimeWindow): Flow<List<LocationFix>> = emptyFlow()

        override fun observeCount(): Flow<Int> = emptyFlow()

        override fun observeLatest(): Flow<LocationFix?> = emptyFlow()

        override fun observeOldest(): Flow<LocationFix?> = emptyFlow()
    }

    /** Counts the written fix records: each one is appended in a single call and is the only text with a `"lat"` key. */
    private class CountingOutput : Appendable {
        var records = 0
            private set

        override fun append(text: CharSequence?): Appendable {
            if (text != null && text.contains("\"lat\"")) records++
            return this
        }

        override fun append(text: CharSequence?, start: Int, end: Int): Appendable = append(text?.subSequence(start, end))

        override fun append(c: Char): Appendable = this
    }

    @Test
    fun tenThousandFixesAreNeverHeldMoreThanOneChunkAtATime() = runTest {
        val output = CountingOutput()
        val fixes = GeneratedFixes(total = 10_000, written = { output.records })

        ExportWriter(fixes, FakeActivityEstimateRepository(), FakeLabelRepository(), FakeParkingMarkRepository()).write(output, anExportHeader(), exportTestSettings(), Duration.ZERO)

        assertEquals(10_000, output.records)
        assertEquals(ExportWriter.CHUNK_SIZE, fixes.largestChunk)
        assertEquals(10, fixes.heldWhenAskedForTheNextChunk.size)
        assertTrue("every chunk is written before the next is read: ${fixes.heldWhenAskedForTheNextChunk}", fixes.heldWhenAskedForTheNextChunk.all { it == 0 })
    }

    @Test
    fun theChunkIsOneThousandRows() {
        assertEquals(1000, ExportWriter.CHUNK_SIZE)
    }
}

package com.bagelorb.dudepark.core.export

import com.bagelorb.dudepark.core.data.LocRepository
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeClassCorrectionRepository
import com.bagelorb.dudepark.core.testing.FakeParkingMarkRepository
import com.bagelorb.dudepark.core.testing.TestKind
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
import org.junit.experimental.categories.Category

/**
 * "Streams" means: the writer asks for the next chunk only after it has written the previous one, so it never holds more than one
 * chunk. The test counts rows (delivered minus written), not heap size.
 */
@Category(TestKind.Logic::class)
class ExportWriterMemoryTest {
    /** A log of [total] locs made up on demand (nothing is stored), that counts how many rows are held by the reader at a time. */
    private class GeneratedLocs(private val total: Int, private val written: () -> Int) : LocRepository {
        var delivered = 0
            private set
        var largestChunk = 0
            private set
        val heldWhenAskedForTheNextChunk = mutableListOf<Int>()

        override suspend fun readInChunks(window: TimeWindow, chunkSize: Int, consume: suspend (List<Loc>) -> Unit) {
            while (delivered < total) {
                heldWhenAskedForTheNextChunk += delivered - written()
                val size = minOf(chunkSize, total - delivered)
                val chunk = List(size) { aLocAt(delivered + it) }
                delivered += size
                largestChunk = maxOf(largestChunk, size)
                consume(chunk)
            }
        }

        private fun aLocAt(index: Int) = Loc(
            latitude = 52.0 + index * 1e-6, longitude = 5.0, accuracyMeters = 5f, altitudeMeters = null,
            speedMetersPerSecond = null, bearingDegrees = null, time = Instant.ofEpochSecond(1_700_000_000L + index), provider = "gps", extra = null,
        )

        override suspend fun count(window: TimeWindow) = total

        override suspend fun save(loc: Loc) = throw UnsupportedOperationException()

        override fun observeAll(): Flow<List<Loc>> = emptyFlow()

        override fun observeBetween(window: TimeWindow): Flow<List<Loc>> = emptyFlow()

        override fun observeCount(): Flow<Int> = emptyFlow()

        override fun observeLatest(): Flow<Loc?> = emptyFlow()

        override fun observeOldest(): Flow<Loc?> = emptyFlow()
    }

    /** Counts the written loc records: each one is appended in a single call and is the only text with a `"lat"` key. */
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
    fun tenThousandLocsAreNeverHeldMoreThanOneChunkAtATime() = runTest {
        val output = CountingOutput()
        val locs = GeneratedLocs(total = 10_000, written = { output.records })

        ExportWriter(locs, FakeActivityEstimateRepository(), FakeParkingMarkRepository(), FakeClassCorrectionRepository()).write(output, anExportHeader(), exportTestSettings(), Duration.ZERO)

        assertEquals(10_000, output.records)
        assertEquals(ExportWriter.CHUNK_SIZE, locs.largestChunk)
        assertEquals(10, locs.heldWhenAskedForTheNextChunk.size)
        assertTrue("every chunk is written before the next is read: ${locs.heldWhenAskedForTheNextChunk}", locs.heldWhenAskedForTheNextChunk.all { it == 0 })
    }

    @Test
    fun theChunkIsOneThousandRows() {
        assertEquals(1000, ExportWriter.CHUNK_SIZE)
    }
}

package com.bagelorb.dudepark.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.database.ActivityEstimateEntity
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.database.LocEntity
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.testing.TestKind
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Keyset paging on `id` through the real repositories on a real in-memory Room database. */
@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Database::class)
class ChunkedReadTest {
    private lateinit var database: DudeParkDatabase
    private lateinit var locs: LocRepository
    private lateinit var estimates: ActivityEstimateRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, DudeParkDatabase::class.java).allowMainThreadQueries().build()
        locs = RoomLocRepository(database.locDao())
        estimates = RoomActivityEstimateRepository(database.activityEstimateDao())
    }

    @After
    fun tearDown() = database.close()

    private suspend fun insertLocs(count: Int, timeOf: (Int) -> Long = { 1_000L + it }) = database.locDao().insertAll(
        List(count) {
            LocEntity(
                latitude = it.toDouble(), longitude = 5.0, accuracyMeters = null, altitudeMeters = null,
                speedMetersPerSecond = null, bearingDegrees = null, timeMillis = timeOf(it), provider = "gps", extra = null,
            )
        },
    )

    private suspend fun locChunks(window: TimeWindow = TimeWindow(null, null), size: Int = 1000): List<List<Loc>> =
        buildList { locs.readInChunks(window, size) { add(it) } }

    @Test
    fun everyLocIsReadOnceAcrossTheChunkBoundaries() = runTest {
        insertLocs(2500)

        val chunks = locChunks()

        assertEquals(listOf(1000, 1000, 500), chunks.map { it.size })
        assertEquals((0 until 2500).map { it.toDouble() }, chunks.flatten().map { it.latitude })
    }

    @Test
    fun anExactMultipleOfTheChunkSizeEndsWithoutAnEmptyChunk() = runTest {
        insertLocs(2000)

        assertEquals(listOf(1000, 1000), locChunks().map { it.size })
    }

    @Test
    fun noLocsGiveNoChunks() = runTest {
        assertEquals(emptyList<List<Loc>>(), locChunks())
    }

    @Test
    fun locsComeInIdOrderEvenWhenTheirTimesAreNot() = runTest {
        insertLocs(5) { 10_000L - it } // later ids are older

        assertEquals(listOf(0.0, 1.0, 2.0, 3.0, 4.0), locChunks(size = 2).flatten().map { it.latitude })
    }

    @Test
    fun theWindowKeepsFromAndDropsTo() = runTest {
        insertLocs(10) // times 1000..1009

        val chunks = locChunks(TimeWindow(1003, 1007), size = 3)

        assertEquals(listOf(3.0, 4.0, 5.0, 6.0), chunks.flatten().map { it.latitude })
        assertEquals(listOf(3, 1), chunks.map { it.size })
    }

    @Test
    fun countCountsTheLocsInsideTheWindow() = runTest {
        insertLocs(10)

        assertEquals(4, locs.count(TimeWindow(1003, 1007)))
        assertEquals(10, locs.count(TimeWindow(null, null)))
    }

    @Test
    fun estimatesAreReadInChunksAndCountedToo() = runTest {
        database.activityEstimateDao().insertAll(
            List(2300) {
                ActivityEstimateEntity(
                    timeMillis = 1_000L + it, inVehicle = null, onBicycle = null, onFoot = null, walking = null, running = null,
                    still = it % 101, tilting = null, unknown = null,
                )
            },
        )

        val chunks = buildList<List<ActivityEstimate>> { estimates.readInChunks(TimeWindow(null, null), 1000) { add(it) } }

        assertEquals(listOf(1000, 1000, 300), chunks.map { it.size })
        assertEquals(2300, chunks.flatten().map { it.time.toEpochMilli() }.toSet().size)
        assertEquals(2300, estimates.count(TimeWindow(null, null)))
    }
}

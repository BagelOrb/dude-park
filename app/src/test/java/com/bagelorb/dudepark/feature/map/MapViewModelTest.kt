package com.bagelorb.dudepark.feature.map

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.data.LocationFixRepository
import com.bagelorb.dudepark.core.data.RoomActivityEstimateRepository
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.data.RoomLocationFixRepository
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.testing.aFix
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** [MapViewModel] on the real repository and an in-memory Room database. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class MapViewModelTest {
    private lateinit var database: DudeParkDatabase
    private lateinit var repository: LocationFixRepository
    private lateinit var activityRepository: ActivityEstimateRepository

    private val clock = Clock.fixed(Instant.parse("2026-01-01T12:00:00Z"), ZoneOffset.UTC)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, DudeParkDatabase::class.java).allowMainThreadQueries().build()
        repository = RoomLocationFixRepository(database.locationFixDao())
        activityRepository = RoomActivityEstimateRepository(database.activityEstimateDao())
    }

    @After
    fun tearDown() {
        database.close()
        Dispatchers.resetMain()
    }

    /** Room delivers on its own thread, so wait (up to Turbine's timeout) for a state that satisfies [accept]. */
    private suspend fun ReceiveTurbine<MapUiState>.awaitFeatures(accept: (MapFeatures) -> Boolean = { true }): MapFeatures {
        while (true) {
            val features = awaitItem().features
            if (features != null && accept(features)) return features
        }
    }

    @Test
    fun anEmptyLogGivesLoadedStateWithNoPoints() = runTest {
        MapViewModel(repository, activityRepository, testSettingsRepository(), clock, onTestThread()).uiState.test {
            val features = awaitFeatures()

            assertEquals(emptyList<FixPoint>(), features.points)
            assertEquals(CameraTarget.Default, features.camera)
        }
    }

    @Test
    fun theStateIsNotLoadedBeforeTheRepositoryHasEmitted() = runTest {
        val vm = MapViewModel(repository, activityRepository, testSettingsRepository(), clock, onTestThread())

        assertNull(vm.uiState.value.features)
    }

    @Test
    fun aFixSavedWhileTheMapIsOpenAppearsAsAnotherPoint() = runTest {
        repository.save(aFix(latitude = 1.0, time = Instant.parse("2026-01-01T10:00:00Z")))
        MapViewModel(repository, activityRepository, testSettingsRepository(), clock, onTestThread()).uiState.test {
            assertEquals(1, awaitFeatures().points.size)

            repository.save(aFix(latitude = 2.0, time = Instant.parse("2026-01-01T10:01:00Z")))

            val updated = awaitFeatures { it.points.size == 2 }
            assertEquals(listOf(1.0, 2.0), updated.points.map { it.position.latitude })
            assertEquals(listOf(1.0), updated.line.map { it.from.latitude })
            assertEquals(listOf(2.0), updated.line.map { it.to.latitude })
        }
    }

    @Test
    fun anEstimateSavedWhileTheMapIsOpenAppearsOnTheMatchingPoint() = runTest {
        repository.save(aFix(time = Instant.parse("2026-01-01T10:01:00Z")))
        MapViewModel(repository, activityRepository, testSettingsRepository(), clock, onTestThread()).uiState.test {
            assertNull(awaitFeatures().points.single().activity)

            val estimate = ActivityEstimate(Instant.parse("2026-01-01T10:00:30Z"), mapOf(ActivityType.IN_VEHICLE to 75))
            activityRepository.save(estimate)

            assertEquals(estimate, awaitFeatures { it.points.single().activity != null }.points.single().activity)
        }
    }

    @Test
    fun aHiddenInaccurateFixIsNotAnEndpointOfTheLine() = runTest {
        repository.save(aFix(latitude = 1.0, accuracyMeters = 5f, time = Instant.parse("2026-01-01T10:00:00Z")))
        repository.save(aFix(latitude = 2.0, accuracyMeters = 500f, time = Instant.parse("2026-01-01T10:01:00Z")))
        repository.save(aFix(latitude = 3.0, accuracyMeters = 5f, time = Instant.parse("2026-01-01T10:02:00Z")))
        MapViewModel(repository, activityRepository, testSettingsRepository(), clock, onTestThread()).uiState.test {
            val features = awaitFeatures { it.points.size == 2 }

            assertEquals(listOf(1.0 to 3.0), features.line.map { it.from.latitude to it.to.latitude })
        }
    }
}

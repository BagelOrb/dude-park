package com.bagelorb.dudepark.feature.tracking

import com.bagelorb.dudepark.core.testing.TestKind
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.Logic::class)
class TrackingStateTest {
    // A Start at that very moment needs the reason, to know that it can't go on with the recording that failed.
    @Test
    fun whoSeesTrackingEndByAFailureCanAlreadyReadWhy() = runTest(UnconfinedTestDispatcher()) {
        val state = TrackingState()
        state.set(true)
        var seen: List<TrackingFailure?> = emptyList()
        launch {
            state.isTracking.first { !it }
            seen = listOf(state.lastFailure, state.failure.value)
        }

        state.fail(TrackingFailure.StorageFailed)

        assertEquals(listOf(TrackingFailure.StorageFailed, TrackingFailure.StorageFailed), seen)
    }
}

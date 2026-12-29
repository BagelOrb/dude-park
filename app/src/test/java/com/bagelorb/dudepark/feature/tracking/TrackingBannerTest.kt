package com.bagelorb.dudepark.feature.tracking

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.bagelorb.dudepark.core.testing.ComposeHost
import com.bagelorb.dudepark.core.testing.TestKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Screen::class)
class TrackingBannerTest {
    private fun textsOf(state: TrackingUiState) = ComposeHost { TrackingBannerContent(state, onStart = {}, onDetails = {}) }
        .nodes().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }

    @Test
    fun itIsSilentWhileTrackingRunsAndBeforeAnythingIsKnown() {
        assertEquals(emptyList<String>(), textsOf(TrackingUiState(isTracking = true, isLoaded = true)))
        assertEquals(emptyList<String>(), textsOf(TrackingUiState()))
    }

    @Test
    fun itOffersToStartWhenTrackingIsOff() {
        assertTrue(textsOf(TrackingUiState(isLoaded = true)).containsAll(listOf("Start tracking", "Tracking details")))
    }
}

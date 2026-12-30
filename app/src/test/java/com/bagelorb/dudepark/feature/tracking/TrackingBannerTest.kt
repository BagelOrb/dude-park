package com.bagelorb.dudepark.feature.tracking

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.bagelorb.dudepark.core.testing.ComposeHost
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.TestTheme
import com.bagelorb.dudepark.core.testing.shoot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h800dp-xhdpi")
@Category(TestKind.Screen::class)
class TrackingBannerTest {
    private fun textsOf(state: TrackingUiState) = textsOf(ComposeHost { TrackingBannerContent(state, onStart = {}, onDetails = {}) })

    private fun textsOf(host: ComposeHost) = host.nodes().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }

    @Test
    fun itIsSilentWhileTrackingRunsAndBeforeAnythingIsKnown() {
        assertEquals(emptyList<String>(), textsOf(TrackingUiState(isTracking = true, isLoaded = true)))
        assertEquals(emptyList<String>(), textsOf(TrackingUiState()))
    }

    @Test
    fun itSaysThatTrackingIsOnButRecordsNothing() {
        val texts = Blindness.entries.map { blindness ->
            val host = ComposeHost {
                TestTheme {
                    TrackingBannerContent(TrackingUiState(isTracking = true, blindness = blindness, isLoaded = true), onStart = {}, onDetails = {})
                }
            }
            host.shoot("tracking-banner-blind-${blindness.name}")
            textsOf(host)
        }

        assertEquals("Location is off. Turn it on in quick settings.", texts[0].first())
        assertEquals("No location is coming in.", texts[Blindness.NoLocs.ordinal].first())
        assertTrue(texts.all { it.size == 2 && it.last() == "Tracking details" })
    }

    @Test
    fun theTrackingScreenSaysItOnceToo() {
        val host = ComposeHost {
            TestTheme {
                TrackingContent(
                    TrackingUiState(isTracking = true, blindness = Blindness.LocationOff, problem = TrackingProblem.LocationOff, isLoaded = true),
                    onStart = {}, onStop = {}, onOpenAppSettings = {}, onOpenSettings = {},
                )
            }
        }
        assertEquals(1, textsOf(host).count { it.startsWith("Location is off") })

        val noLocs = ComposeHost {
            TestTheme {
                TrackingContent(
                    TrackingUiState(isTracking = true, blindness = Blindness.NoLocs, isLoaded = true),
                    onStart = {}, onStop = {}, onOpenAppSettings = {}, onOpenSettings = {},
                )
            }
        }
        noLocs.shoot("tracking-blind-NoLocs")
        assertEquals(1, textsOf(noLocs).count { it.startsWith("No location is coming in. Without reception") })
    }

    @Test
    fun withoutBackgroundAccessTheTrackingScreenLeadsToTheAppSettings() {
        val host = ComposeHost {
            TestTheme {
                TrackingContent(
                    TrackingUiState(isTracking = true, blindness = Blindness.NoBackgroundAccess, isLoaded = true),
                    onStart = {}, onStop = {}, onOpenAppSettings = {}, onOpenSettings = {},
                )
            }
        }
        host.shoot("tracking-blind-NoBackgroundAccess")

        assertTrue("Open app settings" in textsOf(host))
    }

    @Test
    fun afterARefusedResumeTheTrackingScreenSaysWhatToAllow() {
        val state = TrackingUiState(failure = TrackingFailure.NotResumed, hints = listOf(TrackingHint.MayNotResume), isLoaded = true)
        val host = ComposeHost {
            TestTheme { TrackingContent(state, onStart = {}, onStop = {}, onOpenAppSettings = {}, onOpenSettings = {}) }
        }
        host.shoot("tracking-not-resumed")
        assertTrue(textsOf(host).any { it.startsWith("If the phone restarts") })

        val banner = ComposeHost { TestTheme { TrackingBannerContent(state, onStart = {}, onDetails = {}) } }
        banner.shoot("tracking-banner-not-resumed")
        assertEquals("Android didn't let tracking resume. Location allowed all the time usually prevents this.", textsOf(banner).first())
    }

    @Test
    fun whatTheUserCouldStillAllowSharesOneButton() {
        for (hints in listOf(listOf(TrackingHint.BackgroundRestricted), TrackingHint.entries.toList())) {
            val state = TrackingUiState(isTracking = true, hints = hints, isLoaded = true)
            val host = ComposeHost {
                TestTheme { TrackingContent(state, onStart = {}, onStop = {}, onOpenAppSettings = {}, onOpenSettings = {}) }
            }
            host.shoot(if (hints.size == 1) "tracking-hint-restricted" else "tracking-hints-all")

            assertEquals(1, textsOf(host).count { it.startsWith("Android restricts the app in the background") })
            assertEquals(1, textsOf(host).count { it == "Open app settings" })
        }
    }

    @Test
    fun eachFailureHasItsOwnText() {
        val texts = TrackingFailure.entries.map { failure ->
            val state = TrackingUiState(failure = failure, isLoaded = true)
            ComposeHost {
                TestTheme { TrackingContent(state, onStart = {}, onStop = {}, onOpenAppSettings = {}, onOpenSettings = {}) }
            }.shoot("tracking-failure-${failure.name}")
            val banner = ComposeHost { TestTheme { TrackingBannerContent(state, onStart = {}, onDetails = {}) } }
            banner.shoot("tracking-banner-failure-${failure.name}")
            textsOf(banner).first()
        }

        assertEquals(TrackingFailure.entries.size, texts.distinct().size)
    }

    @Test
    fun itOffersToStartWhenTrackingIsOff() {
        assertTrue(textsOf(TrackingUiState(isLoaded = true)).containsAll(listOf("Start tracking", "Tracking details")))
    }
}

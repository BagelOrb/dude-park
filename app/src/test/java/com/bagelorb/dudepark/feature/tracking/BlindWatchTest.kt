package com.bagelorb.dudepark.feature.tracking

import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.testing.FakeLocationPrerequisites
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category

/** With a loc each minute, and a warning when one is 15 minutes late, so after 16 minutes. */
@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.Logic::class)
class BlindWatchTest {
    private val trackingState = TrackingState()
    private val phone = FakeLocationPrerequisites(backgroundLocation = true)
    private val mayBeSilent = MutableStateFlow(false)
    private val settings = testSettingsRepository(overrides = mapOf(SettingKeys.SPARSE_INTERVAL_SECONDS.name to 60))

    private val blindness get() = trackingState.blindness.value

    private fun TestScope.startWatch(isResumed: Boolean = false) =
        launch { BlindWatch(trackingState, phone, mayBeSilent, settings, testTimeSource).run(isResumed) }.also { runCurrent() }

    private fun watching(isResumed: Boolean = false, block: suspend TestScope.() -> Unit) = runTest {
        val job = startWatch(isResumed)
        block()
        job.cancel()
    }

    private fun TestScope.pass(minutes: Int) {
        advanceTimeBy(minutes.minutes)
        runCurrent()
    }

    private fun TestScope.loc() {
        trackingState.onLocSaved()
        runCurrent()
    }

    private fun TestScope.locationSwitch(on: Boolean) {
        phone.locationEnabled = on
        runCurrent()
    }

    @Test
    fun aRecordingWithoutLocsIsBlindOnceALocIsTooLate() = watching {
        pass(15)
        assertNull(blindness)
        pass(1)

        assertEquals(Blindness.NoLocs, blindness)
    }

    // With locs every two minutes a limit of one minute would give a warning on each ride.
    @Test
    fun aLocIsOnlyLateAfterTheLongestTimeBetweenTwo() {
        settings.set(SettingKeys.SPARSE_INTERVAL_SECONDS.name, 120)
        settings.set(SettingKeys.NO_LOCS_MINUTES.name, 1)
        watching {
            pass(2)
            assertNull(blindness)
            pass(1)

            assertEquals(Blindness.NoLocs, blindness)
        }
    }

    @Test
    fun locsThatKeepComingKeepItQuiet() = watching {
        repeat(10) {
            pass(14)
            loc()
        }

        assertNull(blindness)
    }

    @Test
    fun aLocEndsTheBlindnessAndTheWatchGoesOn() = watching {
        pass(16)
        loc()
        assertNull(blindness)
        pass(16)

        assertEquals(Blindness.NoLocs, blindness)
    }

    @Test
    fun aRareLocIsNotLateBeforeItIsDue() {
        settings.set("tracking.fixIntervalSeconds", 3600)
        watching {
            pass(74)
            assertNull(blindness)
            pass(1)
            assertEquals(Blindness.NoLocs, blindness)
        }
    }

    @Test
    fun whileGpsRestsNothingIsLate() = watching {
        mayBeSilent.value = true
        pass(600)

        assertNull(blindness)
    }

    // Google can be sure of Still at each traffic light: that must not put the warning off for ever.
    @Test
    fun aShortStandstillOnlyPausesTheCount() = watching {
        repeat(3) {
            pass(5)
            mayBeSilent.value = true
            pass(5)
            mayBeSilent.value = false
            runCurrent()
        }
        assertNull(blindness)
        pass(1)

        assertEquals(Blindness.NoLocs, blindness)
    }

    @Test
    fun aStandstillDoesNotEndTheBlindness() = watching {
        pass(16)
        mayBeSilent.value = true
        pass(1)

        assertEquals(Blindness.NoLocs, blindness)
    }

    @Test
    fun locationSwitchedOffIsNoticedAtOnceAlsoWhileGpsRests() = watching {
        mayBeSilent.value = true
        locationSwitch(on = false)
        assertEquals(Blindness.LocationOff, blindness)
        locationSwitch(on = true)

        assertNull(blindness)
    }

    @Test
    fun afterSwitchingLocationOnTheCountBeginsAnew() = watching {
        pass(16)
        locationSwitch(on = false)
        assertEquals(Blindness.LocationOff, blindness)
        locationSwitch(on = true)
        pass(15)
        assertNull(blindness)
        pass(1)

        assertEquals(Blindness.NoLocs, blindness)
    }

    @Test
    fun aResumedRecordingThatMayNotUseLocationInTheBackgroundSaysSo() {
        phone.backgroundLocation = false
        watching(isResumed = true) {
            pass(16)
            assertEquals(Blindness.NoBackgroundAccess, blindness)
        }
    }

    // Started from the app, a recording needs no background location.
    @Test
    fun aRecordingTheUserStartedDoesNotBlameTheBackgroundAccess() {
        phone.backgroundLocation = false
        watching {
            pass(16)
            assertEquals(Blindness.NoLocs, blindness)
        }
    }

    @Test
    fun theBlindnessEndsWithTheRecording() = runTest {
        val job = startWatch()
        pass(16)

        job.cancelAndJoin()

        assertNull(blindness)
    }

    @Test
    fun aNewRecordingIsNotBlindBecauseOfTheOldOne() = runTest {
        val old = startWatch()
        locationSwitch(on = false)
        old.cancel()
        val new = startWatch()

        assertEquals(Blindness.LocationOff, blindness)
        locationSwitch(on = true)
        pass(15)
        assertNull(blindness)
        new.cancel()
    }
}

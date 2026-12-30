package com.bagelorb.dudepark.feature.tracking

import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.set
import com.bagelorb.dudepark.core.testing.FakeTrackingController
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = FakeHostApplication::class)
@Category(TestKind.Android::class)
class TrackingResumerTest {
    private val switch = TrackingSwitch.of(ApplicationProvider.getApplicationContext())

    /** The switch in the process of before the restart. */
    private val earlier = TrackingSwitch.of(ApplicationProvider.getApplicationContext())
    private val state = TrackingState()
    private val controller = FakeTrackingController()
    private val settings = testSettingsRepository()
    private val resumer = TrackingResumer(switch, state, controller, settings)

    @Test
    fun trackingThatWasOnResumes() {
        earlier.isOn = true

        resumer.onRestarted()

        assertEquals(1, controller.resumeCalls)
        assertTrue(switch.isOn)
    }

    @Test
    fun trackingThatWasNeverStartedStaysOff() {
        resumer.onRestarted()

        assertEquals(0, controller.resumeCalls)
    }

    @Test
    fun trackingThatRunsAlreadyIsLeftAlone() {
        earlier.isOn = true
        state.set(true)

        resumer.onRestarted()

        assertEquals(0, controller.resumeCalls)
    }

    @Test
    fun withTheSettingOffItStaysOffAlsoWhenTheSettingIsTurnedOnLater() {
        earlier.isOn = true
        settings.set(SettingKeys.RESUME_AFTER_RESTART, false)
        resumer.onRestarted()
        assertFalse(switch.isOn)

        settings.set(SettingKeys.RESUME_AFTER_RESTART, true)
        resumer.onRestarted()

        assertEquals(0, controller.resumeCalls)
    }

    @Test
    fun aStartJustBeforeItIsToldOfTheRestartStaysWanted() {
        settings.set(SettingKeys.RESUME_AFTER_RESTART, false)
        switch.isOn = true // the recording isn't running yet

        resumer.onRestarted()

        assertTrue(switch.isOn)
    }

    @Test
    fun theSettingLeavesTrackingThatRunsWanted() {
        earlier.isOn = true
        state.set(true)
        settings.set(SettingKeys.RESUME_AFTER_RESTART, false)

        resumer.onRestarted()

        assertTrue(switch.isOn)
    }
}

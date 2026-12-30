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
    private val state = TrackingState()
    private val controller = FakeTrackingController()
    private val settings = testSettingsRepository()
    private val resumer = TrackingResumer(switch, state, controller, settings)

    @Test
    fun trackingThatWasOnResumes() {
        switch.isOn = true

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
        switch.isOn = true
        state.set(true)

        resumer.onRestarted()

        assertEquals(0, controller.resumeCalls)
    }

    @Test
    fun withTheSettingOffItStaysOffAlsoWhenTheSettingIsTurnedOnLater() {
        switch.isOn = true
        settings.set(SettingKeys.RESUME_AFTER_RESTART, false)
        resumer.onRestarted()
        assertFalse(switch.isOn)

        settings.set(SettingKeys.RESUME_AFTER_RESTART, true)
        resumer.onRestarted()

        assertEquals(0, controller.resumeCalls)
    }

    @Test
    fun theSettingLeavesTrackingThatRunsWanted() {
        switch.isOn = true
        state.set(true)
        settings.set(SettingKeys.RESUME_AFTER_RESTART, false)

        resumer.onRestarted()

        assertTrue(switch.isOn)
    }
}

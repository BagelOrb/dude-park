package com.bagelorb.dudepark.core.settings

import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class ParkPinRulesOfTest {
    @Test
    fun theRunningPaceIsNeverBelowTheWalkingPace() {
        val settings = testSettingsRepository()
        settings.set(SettingKeys.PINS_WALK_METERS_PER_MINUTE, 250)
        settings.set(SettingKeys.PINS_RUN_METERS_PER_MINUTE, 130)

        assertEquals(250.0, parkPinRulesOf(settings.settings.value).runMetersPerMinute, 0.0)
    }
}

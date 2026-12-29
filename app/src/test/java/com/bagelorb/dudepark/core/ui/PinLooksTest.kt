package com.bagelorb.dudepark.core.ui

import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testSettingsSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class PinLooksTest {
    @Test
    fun everyLogoAndColourThatCanBeChosenExistsAndTheOtherWayRound() {
        listOf(SettingKeys.PINS_VEHICLE_ICON, SettingKeys.PINS_BICYCLE_ICON).forEach { key ->
            assertEquals(PinIcon.entries.map { it.option }, testSettingsSpec.def(key.name).options)
        }
        listOf(SettingKeys.PINS_VEHICLE_COLOR, SettingKeys.PINS_BICYCLE_COLOR).forEach { key ->
            assertEquals(PinColor.entries.map { it.option }, testSettingsSpec.def(key.name).options)
        }
    }

    @Test
    fun eachLogoIsTheDrawableOfItsName() = PinIcon.entries.forEach { icon ->
        val name = "ic_pin_" + icon.option.replace(Regex("[A-Z]")) { "_" + it.value.lowercase() }
        assertEquals(name, R.drawable::class.java.getField(name).getInt(null), icon.drawable)
    }

    @Test
    fun aVehicleThatIsOrWasTrackedIsNoGuess() {
        val look = PinLook(PinIcon.CAR, PinColor.BLUE)
        val car = Vehicle(1, Transport.VEHICLE, 0, color = "red")

        assertEquals(look.copy(color = PinColor.RED), look.of(car))
        assertEquals("former", look.copy(color = PinColor.RED), look.of(car.copy(isTracked = false)))
        assertEquals(look.copy(isGuess = true), look.of(car.copy(color = null, isTracked = false)))
        assertEquals(look.copy(isGuess = true), look.of(null))
    }

    /** The WCAG contrast for graphics is 3. */
    @Test
    fun aWhiteLogoShowsOnEveryColour() = PinColor.entries.forEach { color ->
        fun linear(shift: Int) = (((color.argb shr shift) and 0xFF) / 255.0).let { if (it <= 0.04045) it / 12.92 else Math.pow((it + 0.055) / 1.055, 2.4) }
        val luminance = 0.2126 * linear(16) + 0.7152 * linear(8) + 0.0722 * linear(0)
        assertTrue("$color", 1.05 / (luminance + 0.05) >= 3)
    }
}

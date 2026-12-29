package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category

/** What each overlay hides when it is off. */
@Category(TestKind.Logic::class)
class ParkPinOverlayTest {
    private val pin = ParkPin(1, 1000, 52.0, 4.0, Transport.VEHICLE, 0)
    private val mark = ParkingMark(7, 1000, 52.0, 4.0, "p", 0)

    private fun overlays(rawData: Boolean = true, parkPins: Boolean = true) = shownOverlaysOf(
        checkNotNull(
            testSettingsRepository().settings.value.withValues(
                mapOf(SettingKeys.MAP_SHOW_RAW_DATA.name to rawData, SettingKeys.MAP_SHOW_PARK_PINS.name to parkPins),
            ),
        ),
        listOf(pin),
    )

    @Test
    fun withoutTheRawDataNoLayerIsDrawnAndWithItTheChosenOnes() {
        val chosen = MapLayers(setOf(MapLayer.PARKING))

        assertEquals(emptySet<MapLayer>(), shownLayers(chosen, rawData = false).shown)
        assertEquals(chosen, shownLayers(chosen, rawData = true))
    }

    @Test
    fun theParkingCardGoesWithTheRawData() {
        val state = MapUiState(filters = mapFiltersOf(testSettingsRepository().settings.value), parkingMarks = listOf(mark))
        val tapped = TappedMark(7, logTag(null))

        assertEquals(mark, shownMark(state, overlays(parkPins = false), tapped))
        assertNull(shownMark(state, overlays(rawData = false), tapped))
    }

    @Test
    fun thePinCardGoesWithThePins() {
        assertEquals(pin, shownPin(overlays(rawData = false), 1))
        assertNull(shownPin(overlays(parkPins = false), 1))
        assertNull(shownPin(overlays(), 2))
        assertNull(shownPin(overlays(), null))
    }
}

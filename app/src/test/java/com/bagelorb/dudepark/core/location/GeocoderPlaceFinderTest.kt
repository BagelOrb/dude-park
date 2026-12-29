package com.bagelorb.dudepark.core.location

import android.location.Address
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.domain.pins.Place
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What the platform's addresses mean, on the Android `Address` class (Robolectric supplies it). */
@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Android::class)
class GeocoderPlaceFinderTest {
    private fun address(street: String?) = Address(Locale.ROOT).apply {
        latitude = 52.373
        longitude = 4.893
        thoroughfare = street
        locality = "Amsterdam"
    }

    @Test
    fun onlySomethingInAStreetIsExact() {
        assertEquals(PlaceAnswer.Found(Place(52.373, 4.893), isExact = true), answerOf(listOf(address("Dam"))))
        assertEquals(PlaceAnswer.Found(Place(52.373, 4.893), isExact = false), answerOf(listOf(address(null))))
    }

    @Test
    fun noAddressOrOneWithoutAPlaceIsNotFound() {
        assertEquals(PlaceAnswer.NotFound, answerOf(emptyList()))
        assertEquals(PlaceAnswer.NotFound, answerOf(listOf(Address(Locale.ROOT))))
    }
}

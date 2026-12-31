package com.bagelorb.dudepark.feature.map.parkings

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.domain.parkings.Parking
import com.bagelorb.dudepark.domain.parkings.ParkingSource
import com.bagelorb.dudepark.domain.pins.Place
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What somebody else gets when a parking is shared. */
@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Android::class)
class ShareParkingTest {
    private val redCar = Vehicle(1, Transport.VEHICLE, 0, "Red car")
    private val car = Parking(ParkingSource.Pin(1), 0, Place(52.0123456, 5.25), Transport.VEHICLE, vehicle = redCar)

    private fun sent(parking: Parking): Intent = shareIntentOf(ApplicationProvider.getApplicationContext<Context>(), parking)

    private fun textOf(parking: Parking) = sent(parking).getStringExtra(Intent.EXTRA_TEXT)

    @Test
    fun theNameTheMapLinkAndTheNoteAreSentAsPlainText() {
        val intent = sent(car.copy(note = "Level 3, row B"))

        assertEquals(Intent.ACTION_SEND, intent.action)
        assertEquals("text/plain", intent.type)
        assertEquals(
            "Red car\nhttps://www.google.com/maps/search/?api=1&query=52.0123456%2C5.25\nLevel 3, row B",
            intent.getStringExtra(Intent.EXTRA_TEXT),
        )
    }

    @Test
    fun withoutANoteTheTextEndsAtTheLink() {
        assertEquals("Red car\nhttps://www.google.com/maps/search/?api=1&query=52.0123456%2C5.25", textOf(car))
    }

    @Test
    fun aPlaceSouthAndWestNearZeroHasPlainNumbersInTheLink() {
        val text = textOf(car.copy(place = Place(-33.5, -0.00001)))

        assertEquals("Red car\nhttps://www.google.com/maps/search/?api=1&query=-33.5%2C-0.00001", text)
    }

    @Test
    fun aGuessIsSentWithItsQuestionMark() {
        val guess = car.copy(source = ParkingSource.RideEnd(Transport.VEHICLE, 0, car.place), vehicle = null)

        assertEquals("Car?", textOf(guess)?.lines()?.first())
    }
}

package com.bagelorb.dudepark.feature.map.parkings

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.graphics.Color
import androidx.core.graphics.drawable.toBitmap
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.parkings.Announced
import com.bagelorb.dudepark.core.testing.SimulatedLog
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.domain.parkings.Parking
import com.bagelorb.dudepark.domain.parkings.ParkingSource
import com.bagelorb.dudepark.domain.pins.Place
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class)
@Category(TestKind.Android::class)
class SystemParkingNotificationTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val manager = app.getSystemService(NotificationManager::class.java)
    private val notification = SystemParkingNotification(app)
    private val phone: Loc = SimulatedLog().stay(1).locs.single()

    private fun parking(id: Long, vehicle: Vehicle?, transport: Transport = Transport.VEHICLE, east: Double = 180.0) = Parking(
        ParkingSource.Pin(id), 1_000, Place(phone.latitude, phone.longitude + SimulatedLog.longitudeOf(east) - 5.0), transport, vehicle = vehicle,
    )

    private val redCar = Vehicle(1, Transport.VEHICLE, 0, "Red car")
    private val shown: Notification get() = manager.activeNotifications.single().notification
    private val Notification.title get() = extras.getCharSequence(Notification.EXTRA_TITLE).toString()
    private val Notification.text get() = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
    private val PendingIntent.intent: Intent get() = shadowOf(this).savedIntent

    @Test
    fun itSaysWhichVehicleIsParkedAndHowFarFromThePhone() {
        notification.show(parking(1, redCar), phone, quiet = false, isHeard = true)

        assertEquals("Red car parked", shown.title)
        assertTrue(shown.text, shown.text.orEmpty().matches(Regex("1(79|80) m away at .+")))
        assertEquals(1_000, shown.`when`)
    }

    @Test
    fun ofAGuessItSaysThatTheTripEndedAndWhatIsThere() {
        notification.show(parking(1, null), latest = null, quiet = true, isHeard = false)
        assertEquals("Drive ended" to null, shown.title to shown.text)

        notification.show(parking(1, null, Transport.BICYCLE), latest = null, quiet = true, isHeard = false)
        assertEquals("Bicycle ride ended", shown.title)

        notification.show(parking(1, null), phone, quiet = true, isHeard = false)
        assertTrue(shown.text, shown.text.orEmpty().matches(Regex("Parked vehicle 1(79|80) m away at .+")))
    }

    @Test
    fun aNewerParkingTakesItsPlace() {
        notification.show(parking(1, redCar), phone, quiet = false, isHeard = true)
        notification.show(parking(2, redCar.copy(name = "Van")), phone, quiet = false, isHeard = true)

        assertEquals("Van parked", shown.title)
        assertEquals(2L, notification.announced?.pinId)
    }

    @Test
    fun aSecondOneKnowsWhichParkingItIsAboutUntilItIsGone() {
        assertNull(notification.announced)
        notification.show(parking(7, redCar), phone, quiet = false, isHeard = true)
        assertEquals(Announced(7, isHeard = true), SystemParkingNotification(app).announced)
        notification.show(parking(7, redCar), phone, quiet = true, isHeard = false)
        assertEquals(Announced(7, isHeard = false), SystemParkingNotification(app).announced)

        notification.hide()
        assertNull(notification.announced)
    }

    @Test
    fun aTapAsksForTheDetailsAndTheButtonForTheChangeOfTheLocation() {
        notification.show(parking(6, redCar), phone, quiet = false, isHeard = true)
        notification.show(parking(7, redCar), phone, quiet = false, isHeard = true)

        assertEquals(OpenParking(7, changesLocation = false), openParkingOf(shown.contentIntent.intent))
        assertEquals("Change location", shown.actions.single().title)
        assertEquals(OpenParking(7, changesLocation = true), openParkingOf(shown.actions.single().actionIntent.intent))
    }

    @Test
    fun itOpensTheTaskOfTheAppsIconAndClosesWhatLiesOverIt() {
        notification.show(parking(7, redCar), phone, quiet = false, isHeard = true)

        val intent = shown.contentIntent.intent
        val icon = checkNotNull(app.packageManager.getLaunchIntentForPackage(app.packageName)).setPackage(null)
        assertTrue(intent.filterEquals(icon))
        val flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        assertEquals(flags, intent.flags and flags)
    }

    @Test
    fun itHasAChannelOfItsOwnThatCanMakeASound() {
        notification.show(parking(7, redCar), phone, quiet = false, isHeard = true)

        val channel = manager.notificationChannels.single()
        assertEquals("Parkings" to NotificationManager.IMPORTANCE_DEFAULT, channel.name to channel.importance)
        val loud = shown
        notification.show(parking(7, redCar), phone, quiet = true, isHeard = false)
        assertNotEquals("only the quiet one is without a sound", loud.groupAlertBehavior, shown.groupAlertBehavior)
    }

    /** Android draws only the outline of it. */
    @Test
    fun itsIconIsNotTheFilledSquareOfTheLauncher() {
        notification.show(parking(7, redCar), phone, quiet = false, isHeard = true)

        val icon = checkNotNull(shown.smallIcon.loadDrawable(app)).toBitmap(48, 48)
        assertEquals("transparent at the corner", 0, Color.alpha(icon.getPixel(0, 0)))
        val seen = (0 until 48).sumOf { x -> (0 until 48).count { y -> Color.alpha(icon.getPixel(x, y)) > 128 } }
        assertTrue("$seen", seen in 200..1200)
    }

    @Test
    fun withoutPermissionThereIsNoneAndNothingFails() {
        shadowOf(manager).setNotificationsEnabled(false)
        notification.show(parking(7, redCar), phone, quiet = false, isHeard = true)
        notification.hide()
    }

    @Test
    fun theAppsIconAndAReplayFromTheRecentsListAskForNoParking() {
        notification.show(parking(7, redCar), phone, quiet = false, isHeard = true)

        assertNull(openParkingOf(Intent(Intent.ACTION_MAIN)))
        assertNull(openParkingOf(Intent(shown.contentIntent.intent).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)))
    }
}

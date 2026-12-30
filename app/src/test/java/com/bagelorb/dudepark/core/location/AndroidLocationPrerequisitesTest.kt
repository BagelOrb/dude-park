package com.bagelorb.dudepark.core.location

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.testing.TestKind
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
@Category(TestKind.Android::class)
class AndroidLocationPrerequisitesTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val manager = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    private fun switchLocation(on: Boolean) {
        shadowOf(manager).setLocationEnabled(on)
        app.sendBroadcast(Intent(LocationManager.MODE_CHANGED_ACTION))
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun aRestrictionInTheBackgroundIsReadEachTime() {
        val activityManager = shadowOf(app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager)
        val prerequisites = AndroidLocationPrerequisites(app)
        assertEquals(false, prerequisites.backgroundRestricted())
        activityManager.setBackgroundRestricted(true)
        assertEquals(true, prerequisites.backgroundRestricted())
        activityManager.setBackgroundRestricted(false)
        assertEquals(false, prerequisites.backgroundRestricted())
    }

    @Test
    @Config(sdk = [25])
    fun beforeAndroid9ARestrictionCannotBeRead() {
        assertNull(AndroidLocationPrerequisites(app).backgroundRestricted())
    }

    @Test
    fun theLocationSwitchIsFollowedWhileSomebodyListens() = runTest(UnconfinedTestDispatcher()) {
        switchLocation(on = true)
        val seen = mutableListOf<Boolean>()
        val listening = AndroidLocationPrerequisites(app).observeLocationEnabled().onEach { seen += it }.launchIn(this)
        switchLocation(on = false)
        switchLocation(on = true)

        assertEquals(listOf(true, false, true), seen)
        listening.cancel()
        assertTrue(shadowOf(app).registeredReceivers.none { it.intentFilter.hasAction(LocationManager.MODE_CHANGED_ACTION) })
    }
}

package com.bagelorb.dudepark.core.environment

import android.content.Context
import android.net.ConnectivityManager
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import com.bagelorb.dudepark.core.testing.TestKind
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetwork

@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Android::class)
class NetworkChangesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val manager = context.getSystemService(ConnectivityManager::class.java)
    private val callbacks get() = shadowOf(manager).networkCallbacks

    @Test
    fun theNetworkThereIsIsNoChangeButItsReturnAndAnotherOneAre() = runTest {
        val current = checkNotNull(manager.activeNetwork)
        networkChanges(context).test {
            val callback = callbacks.single()
            callback.onAvailable(current)
            expectNoEvents()

            callback.onLost(current)
            expectNoEvents()
            callback.onAvailable(current)
            awaitItem()

            callback.onAvailable(ShadowNetwork.newInstance(7))
            awaitItem()
        }
    }

    @Test
    fun theFirstNetworkAfterFlightModeIsAChange() = runTest {
        shadowOf(manager).setActiveNetworkInfo(null)
        networkChanges(context).test {
            callbacks.single().onAvailable(ShadowNetwork.newInstance(7))
            awaitItem()
        }
    }

    @Test
    fun flightModeIsNoNetwork() {
        assertTrue(hasNetwork(context))

        shadowOf(manager).setActiveNetworkInfo(null)

        assertFalse(hasNetwork(context))
    }

    @Test
    fun nothingIsWatchedOnceNobodyListens() = runTest {
        networkChanges(context).test { cancelAndIgnoreRemainingEvents() }

        assertEquals(0, callbacks.size)
    }
}

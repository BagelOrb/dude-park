package com.bagelorb.dudepark.core.activity

import android.content.BroadcastReceiver
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.testing.TestKind
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What a start reports. Whether Play services then gives estimates only shows on a phone. */
@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Android::class)
class GoogleActivityUpdatesTest {
    private var permitted = false
    private val updates =
        GoogleActivityUpdates(ApplicationProvider.getApplicationContext<Context>(), BroadcastReceiver::class.java) { permitted }

    @Test
    fun aStartSucceedsOnlyOnceThePermissionIsGranted() {
        assertFalse(updates.start(60_000))

        permitted = true
        assertTrue(updates.start(60_000))
    }
}

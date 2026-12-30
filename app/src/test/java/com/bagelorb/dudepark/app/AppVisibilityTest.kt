package com.bagelorb.dudepark.app

import android.app.Activity
import com.bagelorb.dudepark.core.testing.TestKind
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
@Category(TestKind.Android::class)
class AppVisibilityTest {
    @Test
    fun theAppIsVisibleWhileAnyActivityIsStarted() {
        val isVisible = appVisibility(RuntimeEnvironment.getApplication())
        assertEquals(false, isVisible.value)
        val first = Robolectric.buildActivity(Activity::class.java).create().start()
        val second = Robolectric.buildActivity(Activity::class.java).create().start()
        first.stop()
        assertEquals(true, isVisible.value)
        second.stop()

        assertEquals(false, isVisible.value)
    }
}

package com.bagelorb.dudepark.core.environment

import android.content.Context
import android.content.pm.PackageInfo
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.testing.TestKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Android::class)
class AndroidDeviceEnvironmentTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val environment = AndroidDeviceEnvironment(context, "x.db", "1", "host")

    @Test
    fun withoutPlayServicesThereIsNoVersion() {
        shadowOf(context.packageManager).removePackage("com.google.android.gms")

        assertNull(environment.playServicesVersion())
    }

    @Test
    fun theVersionOfPlayServicesIsItsPackageVersion() {
        val playServices = PackageInfo().apply {
            packageName = "com.google.android.gms"
            versionName = "24.1"
        }
        shadowOf(context.packageManager).installPackage(playServices)

        assertEquals("24.1", environment.playServicesVersion())
    }
}

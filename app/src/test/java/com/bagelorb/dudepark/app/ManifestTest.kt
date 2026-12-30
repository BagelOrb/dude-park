package com.bagelorb.dudepark.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.testing.TestKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The manifest's component names and the parts that open and share export files, checked against the merged manifest. */
@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Android::class)
class ManifestTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val activity = ComponentName(context, MainActivity::class.java)

    private fun handlers(intent: Intent) = context.packageManager.queryIntentActivities(intent, 0).map { it.activityInfo.name }

    private fun view(uri: String, type: String) = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(uri), type).addCategory(Intent.CATEGORY_BROWSABLE)

    private fun send(type: String) = Intent(Intent.ACTION_SEND).setType(type)

    private val mainActivity = MainActivity::class.java.name

    // Literals on purpose: installed apps and Play services hold these names, so a moved or renamed class must fail here.
    @Test
    fun theComponentNamesNeverChange() {
        val flags = PackageManager.GET_ACTIVITIES or PackageManager.GET_RECEIVERS or PackageManager.GET_SERVICES
        val info = context.packageManager.getPackageInfo(context.packageName, flags)

        assertEquals("com.bagelorb.dudepark.app.DudeParkApplication", info.applicationInfo?.className)
        assertTrue("com.bagelorb.dudepark.app.MainActivity" in info.activities.orEmpty().map { it.name })
        assertTrue("com.bagelorb.dudepark.app.ActivityEstimateReceiver" in info.receivers.orEmpty().map { it.name })
        assertTrue("com.bagelorb.dudepark.app.RestartReceiver" in info.receivers.orEmpty().map { it.name })
        assertTrue("com.bagelorb.dudepark.feature.tracking.TrackingService" in info.services.orEmpty().map { it.name })
    }

    // Without it the system settings don't offer "Allow all the time", and tracking can't resume from the background.
    @Test
    fun backgroundLocationCanBeAllowed() {
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)

        assertTrue("android.permission.ACCESS_BACKGROUND_LOCATION" in info.requestedPermissions.orEmpty())
    }

    @Test
    fun viewOfAContentFileOpensTheAppForTheThreeTypesChatAppsUse() {
        listOf("application/json", "application/octet-stream", "text/plain").forEach { type ->
            assertTrue(type, mainActivity in handlers(view("content://com.example.chat/failure.json", type)))
        }
    }

    @Test
    fun viewOfOtherTypesOrOtherSchemesDoesNotOpenTheApp() {
        assertFalse(mainActivity in handlers(view("content://com.example.chat/photo.png", "image/png")))
        assertFalse(mainActivity in handlers(view("https://example.com/failure.json", "application/json")))
    }

    @Test
    fun sendOfTheThreeTypesOffersTheApp() {
        listOf("application/json", "application/octet-stream", "text/plain").forEach { type ->
            assertTrue(type, mainActivity in handlers(send(type)))
        }
        assertFalse(mainActivity in handlers(send("image/png")))
    }

    @Test
    fun theActivityIsSingleTopSoAnOpenAppGetsTheFileInOnNewIntent() {
        assertEquals(ActivityInfo.LAUNCH_SINGLE_TOP, context.packageManager.getActivityInfo(activity, 0).launchMode)
    }

    @Test
    fun theFileProviderGrantsUriPermissionsAndIsNotExported() {
        val provider = context.packageManager.resolveContentProvider("${context.packageName}.fileprovider", 0)

        assertNotNull(provider)
        assertTrue(provider!!.grantUriPermissions)
        assertFalse(provider.exported)
    }
}

package com.bagelorb.dudepark.core.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SharedPreferencesBackupStateTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun theInstallIdIsCreatedOnceAndThenKept() {
        val first = SharedPreferencesBackupState.of(context).installId

        assertEquals(first, SharedPreferencesBackupState.of(context).installId)
        assertEquals(36, first.length)
    }

    @Test
    fun differentInstallsGetDifferentIds() {
        val other = SharedPreferencesBackupState(context.getSharedPreferences("other", Context.MODE_PRIVATE))

        assertNotEquals(SharedPreferencesBackupState.of(context).installId, other.installId)
    }

    @Test
    fun theFileUriIsRememberedAcrossInstances() {
        assertNull(SharedPreferencesBackupState.of(context).fileUri)
        SharedPreferencesBackupState.of(context).fileUri = "content://media/external/file/42"

        assertEquals("content://media/external/file/42", SharedPreferencesBackupState.of(context).fileUri)
    }
}

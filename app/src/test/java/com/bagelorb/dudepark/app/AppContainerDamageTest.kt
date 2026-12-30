package com.bagelorb.dudepark.app

import android.app.Application
import android.content.ContentUris
import android.content.Context
import android.database.DatabaseUtils
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.Process
import androidx.core.net.toUri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.backup.RestoreResult
import com.bagelorb.dudepark.core.backup.SharedPreferencesBackupState
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.database.toEntity
import com.bagelorb.dudepark.core.testing.FakeMediaProvider
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import java.io.File
import java.time.Instant
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowProcess

/** App start on a damaged database: the app's own is the one that is set aside, and the user will be told. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class) // the real one would build a second container on the same files
@Category(TestKind.Database::class)
class AppContainerDamageTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private val file = context.getDatabasePath(DudeParkDatabase.FILE_NAME)

    /** Writes a database of the app with [locs] and damages it from [from], a share of the file, to [until]; returns what it then holds. */
    private fun damagedDatabase(locs: Int, from: Double, until: Double): ByteArray {
        runBlocking {
            Room.databaseBuilder(context, DudeParkDatabase::class.java, DudeParkDatabase.FILE_NAME).build().run {
                locDao().insertAll(List(locs) { aLoc(time = Instant.EPOCH.plusSeconds(60L * it)).toEntity() })
                close()
            }
        }
        val damaged = file.readBytes().also { it.fill(7, (it.size * from).toInt(), (it.size * until).toInt()) }
        file.writeBytes(damaged)
        return damaged
    }

    private fun AppContainer.runIntoTheDamage() = runBlocking {
        withTimeout(10_000) { runCatching { locRepository.observeAll().first() } }
        withTimeout(10_000) { backupState.damage.filterNotNull().first() }
    }

    @Test
    fun aDamagedDatabaseIsKeptAndTold() {
        val damaged = damagedDatabase(locs = 3, from = 0.0, until = 0.01)

        val container = AppContainer(context)
        container.runIntoTheDamage()

        assertArrayEquals(damaged, File(file.path + ".corrupt").readBytes())
        assertFalse("the new one works at once", ShadowProcess.wasKilled(Process.myPid()))
    }

    @Test
    fun damageFoundInUseMakesTheAppStartAgainWithHomeInView() {
        damagedDatabase(locs = 3_000, from = 0.5, until = 1.0)

        AppContainer(context).runIntoTheDamage()

        awaitTrue { ShadowProcess.wasKilled(Process.myPid()) }
        assertEquals(MainActivity::class.java.name, shadowOf(context as Application).nextStartedActivity.component?.className)
    }

    @Test
    fun damageOnTopOfDamageDoesNotKeepRestartingTheApp() {
        SharedPreferencesBackupState.of(context).onDamaged()
        damagedDatabase(locs = 3_000, from = 0.5, until = 1.0)

        AppContainer(context).runIntoTheDamage()

        awaitTrue { File(file.path + ".corrupt").exists() }
        assertFalse(ShadowProcess.wasKilled(Process.myPid()))
    }

    @Test
    fun newDamageAfterTheEarlierOneWasDealtWithRestartsTheAppAgain() {
        SharedPreferencesBackupState.of(context).onDamaged()
        damagedDatabase(locs = 3_000, from = 0.5, until = 1.0)
        val container = AppContainer(context)

        container.backupState.onDealtWith()
        container.runIntoTheDamage()

        awaitTrue { ShadowProcess.wasKilled(Process.myPid()) }
    }

    @Test
    fun aRestoreIsFollowedByABackupSoThatNewDamageOffersAFullCopy() {
        val media = FakeMediaProvider.register()
        SharedPreferencesBackupState.of(context).onDamaged()
        damagedDatabase(locs = 100, from = 0.0, until = 0.0)
        val backup = File(context.cacheDir, "picked.db").also { file.renameTo(it) }
        val container = AppContainer(context)

        val result = runBlocking { container.databaseRestore.restore(Uri.fromFile(backup).toString()) }

        assertEquals(100, (result as RestoreResult.Restored).locsAdded)
        awaitTrue { container.backupState.copies.isNotEmpty() }
        val copy = container.backupState.copies.single()
        val copied = SQLiteDatabase.openDatabase(media.fileOf(ContentUris.parseId(copy.uri.toUri())).path, null, SQLiteDatabase.OPEN_READONLY)
        assertEquals(100, copied.use { DatabaseUtils.queryNumEntries(it, "location_fix") })
    }

    private fun awaitTrue(condition: () -> Boolean) {
        repeat(100) { if (!condition()) Thread.sleep(50) }
        assertTrue(condition())
    }
}

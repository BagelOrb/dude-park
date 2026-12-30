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
import com.bagelorb.dudepark.core.backup.BackupCopy
import com.bagelorb.dudepark.core.backup.BackupKind
import com.bagelorb.dudepark.core.backup.DatabaseDamage
import com.bagelorb.dudepark.core.backup.RestoreResult
import com.bagelorb.dudepark.core.backup.SharedPreferencesBackupState
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.database.LabelEntity
import com.bagelorb.dudepark.core.database.toEntity
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.testing.FakeMediaProvider
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.domain.pins.NewPin
import com.bagelorb.dudepark.domain.pins.PinChanges
import com.bagelorb.dudepark.domain.pins.Place
import java.io.File
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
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

    /** A good database of the app, in the place where a file picker would find it. */
    private val picked = File(context.cacheDir, "picked.db")

    /** Writes a database of the app, and [picked] as a copy of it. */
    private fun writeDatabase(locs: Int = 0, labels: Int = 0) {
        runBlocking {
            Room.databaseBuilder(context, DudeParkDatabase::class.java, DudeParkDatabase.FILE_NAME).build().run {
                locDao().insertAll(List(locs) { aLoc(time = Instant.EPOCH.plusSeconds(60L * it)).toEntity() })
                labelDao().insertAll(List(labels) { LabelEntity(0, it * 60_000L, it * 60_000L + 1, "CAR", null, 0, 0) })
                close()
            }
        }
        file.copyTo(picked)
    }

    /** Damages the database from [from], a share of the file, to [until]; returns what it then holds. */
    private fun damage(from: Double, until: Double): ByteArray {
        val damaged = file.readBytes().also { it.fill(7, (it.size * from).toInt(), (it.size * until).toInt()) }
        file.writeBytes(damaged)
        return damaged
    }

    /**
     * Damages the `labels`, which only a restore reads. The app itself reads most other tables in the background as it starts, so it could
     * run into damage there at any moment.
     */
    private fun damageOutOfReach() {
        writeDatabase(labels = 3_000)
        damage(from = 0.5, until = 1.0)
    }

    /** Has the open database read [damageOutOfReach]; all that the app does about it is done when this returns. */
    private fun AppContainer.runIntoTheDamage() {
        assertFalse("not found yet", File(file.path + ".corrupt").exists())
        assertEquals(RestoreResult.Failed, restorePicked())
        assertTrue(File(file.path + ".corrupt").exists())
    }

    private fun AppContainer.restorePicked() = runBlocking { databaseRestore.restore(Uri.fromFile(picked).toString()) }

    @Test
    fun aDamagedDatabaseIsKeptAndTold() {
        writeDatabase(locs = 3)
        val damaged = damage(from = 0.0, until = 0.01)

        val container = AppContainer(context)
        val locs = runBlocking { container.locRepository.observeAll().first() }

        assertEquals("an empty one took its place", 0, locs.size)
        assertEquals(DatabaseDamage(emptyList()), container.backupState.damage.value)
        assertArrayEquals(damaged, File(file.path + ".corrupt").readBytes())
        assertFalse("the new one works at once", ShadowProcess.wasKilled(Process.myPid()))
    }

    @Test
    fun damageFoundInUseMakesTheAppStartAgainWithHomeInView() {
        damageOutOfReach()

        AppContainer(context).runIntoTheDamage()

        assertTrue(ShadowProcess.wasKilled(Process.myPid()))
        assertEquals(MainActivity::class.java.name, shadowOf(context as Application).nextStartedActivity.component?.className)
    }

    @Test
    fun aFailedRecordingWaitsForTheRestartThatDamageCauses() {
        damageOutOfReach()
        val container = AppContainer(context)
        assertTrue("nothing found yet", container.isOutlastedSoon())

        container.runIntoTheDamage()

        assertFalse(container.isOutlastedSoon())
    }

    @Test
    fun aFailedRecordingDoesNotWaitAfterDamageWithoutARestart() {
        writeDatabase(locs = 3)
        damage(from = 0.0, until = 0.01)
        val container = AppContainer(context)
        runBlocking { container.locRepository.observeAll().first() }

        assertEquals(DatabaseDamage(emptyList()), container.backupState.damage.value)
        assertTrue(container.isOutlastedSoon())
    }

    @Test
    fun aFailedRecordingDoesNotWaitAfterDamageOnTopOfDamage() {
        SharedPreferencesBackupState.of(context).onDamaged()
        damageOutOfReach()
        val container = AppContainer(context)

        container.runIntoTheDamage()
        container.backupState.onDealtWith() // says nothing about what was decided then

        assertTrue(container.isOutlastedSoon())
    }

    private fun AppContainer.isOutlastedSoon() = runBlocking { withTimeoutOrNull(500) { outlastRestart() } != null }

    @Test
    fun damageOnTopOfDamageDoesNotKeepRestartingTheApp() {
        SharedPreferencesBackupState.of(context).onDamaged()
        damageOutOfReach()

        AppContainer(context).runIntoTheDamage()

        assertFalse(ShadowProcess.wasKilled(Process.myPid()))
    }

    @Test
    fun newDamageAfterTheEarlierOneWasDealtWithRestartsTheAppAgain() {
        SharedPreferencesBackupState.of(context).onDamaged()
        damageOutOfReach()
        val container = AppContainer(context)

        container.backupState.onDealtWith()
        container.runIntoTheDamage()

        assertTrue(ShadowProcess.wasKilled(Process.myPid()))
    }

    @Test
    fun aRestoreIsFollowedByABackupSoThatNewDamageOffersAFullCopy() {
        val media = FakeMediaProvider.register()
        SharedPreferencesBackupState.of(context).onDamaged()
        writeDatabase(locs = 100)
        file.delete()
        val container = AppContainer(context)

        val result = container.restorePicked()

        assertEquals(100, (result as RestoreResult.Restored).locsAdded)
        awaitTrue { container.backupState.copies(BackupKind.FULL).isNotEmpty() }
        val copy = container.backupState.copies(BackupKind.FULL).single()
        val copied = SQLiteDatabase.openDatabase(media.fileOf(ContentUris.parseId(copy.uri.toUri())).path, null, SQLiteDatabase.OPEN_READONLY)
        assertEquals(100, copied.use { DatabaseUtils.queryNumEntries(it, "location_fix") })
    }

    @Test
    fun whatTheAppSetsByItselfGetsASmallCopyAlsoWhileTracking() {
        FakeMediaProvider.register()
        val container = AppContainer(context)
        container.settingsRepository.set("tracking.backupAfterEditSeconds", 1)
        container.trackingState.set(true)
        val pin = NewPin(Transport.VEHICLE, 1_000, Place(52.0, 4.0))

        runBlocking { container.parkPinRepository.apply(PinChanges(emptyMap(), emptySet(), listOf(pin))) }

        awaitTrue { container.backupState.copies(BackupKind.SMALL).isNotEmpty() }
        assertEquals(emptyList<BackupCopy>(), container.backupState.copies(BackupKind.FULL))
    }

    private fun awaitTrue(condition: () -> Boolean) {
        repeat(100) { if (!condition()) Thread.sleep(50) }
        assertTrue(condition())
    }
}

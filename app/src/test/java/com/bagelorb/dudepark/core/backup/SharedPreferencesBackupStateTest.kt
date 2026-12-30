package com.bagelorb.dudepark.core.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.testing.TestKind
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Android::class)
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

    private val noon = Instant.parse("2026-03-05T12:00:00Z")
    private val old = BackupCopy("content://media/external/file/42", noon, 1_000)
    private val new = BackupCopy("content://media/external/file/43", noon.plusSeconds(60), 2_000)

    @Test
    fun theCopiesAreRememberedAcrossInstancesNewestFirst() {
        assertEquals(emptyList<BackupCopy>(), SharedPreferencesBackupState.of(context).copies)
        SharedPreferencesBackupState.of(context).addCopy(old) { it }
        SharedPreferencesBackupState.of(context).addCopy(new) { it }

        assertEquals(listOf(new, old), SharedPreferencesBackupState.of(context).copies)
    }

    @Test
    fun aCopyThatIsNotKeptIsReturnedAndForgotten() {
        val state = SharedPreferencesBackupState.of(context)
        state.addCopy(old) { it }

        assertEquals(listOf(old), state.addCopy(new) { emptyList() })
        assertEquals(listOf(new), state.copies)
    }

    @Test
    fun theOneCopyOfAnEarlierVersionIsStillKnown() {
        context.getSharedPreferences("backup", Context.MODE_PRIVATE).edit()
            .putString("file_uri", old.uri).putLong("last_backup_at", noon.toEpochMilli()).commit()

        val state = SharedPreferencesBackupState.of(context)
        val known = old.copy(bytes = null)
        assertEquals("its size was not remembered", listOf(known), state.copies)
        state.addCopy(new) { it }
        assertEquals(listOf(new, known), SharedPreferencesBackupState.of(context).copies)
    }

    @Test
    fun aKeptCopyWhoseSizeWasFoundOutIsNotReturned() {
        val state = SharedPreferencesBackupState.of(context)
        state.addCopy(old.copy(bytes = null)) { it }

        assertEquals(emptyList<BackupCopy>(), state.addCopy(new) { listOf(old) })
        assertEquals(listOf(new, old), state.copies)
    }

    @Test
    fun afterDamageTheCopiesFromBeforeAreOutOfReachAndTheNewestIsRemembered() {
        val state = SharedPreferencesBackupState.of(context)
        state.addCopy(old) { it }
        state.addCopy(new) { it }

        state.onDamaged()

        assertEquals(emptyList<BackupCopy>(), SharedPreferencesBackupState.of(context).copies)
        val damage = DatabaseDamage(new)
        assertEquals(damage, state.damage.value)
        assertEquals(damage, SharedPreferencesBackupState.of(context).damage.value)
    }

    @Test
    fun damageOnTopOfDamageStillPointsToTheCopyFromBeforeTheFirst() {
        val state = SharedPreferencesBackupState.of(context)
        state.addCopy(old) { it }
        state.onDamaged()
        state.addCopy(new) { it }

        state.onDamaged()

        assertEquals(DatabaseDamage(old), state.damage.value)
        assertEquals(emptyList<BackupCopy>(), state.copies)
    }

    @Test
    fun damageIsOnTopOnlyWhileTheEarlierOneWasNotDealtWith() {
        assertFalse(SharedPreferencesBackupState.of(context).onDamaged())
        val state = SharedPreferencesBackupState.of(context)
        assertTrue("also after a restart", state.onDamaged())

        state.onDealtWith()

        assertFalse(state.onDamaged())
    }

    @Test
    fun damageWithoutAnyCopyIsRememberedToo() {
        SharedPreferencesBackupState.of(context).onDamaged()

        assertEquals(DatabaseDamage(null), SharedPreferencesBackupState.of(context).damage.value)
    }

    @Test
    fun damageThatWasDealtWithIsForgottenButItsCopiesStayOutOfReach() {
        val state = SharedPreferencesBackupState.of(context)
        state.addCopy(old) { it }
        state.onDamaged()

        state.onDealtWith()

        assertNull(state.damage.value)
        assertNull(SharedPreferencesBackupState.of(context).damage.value)
        assertEquals(emptyList<BackupCopy>(), state.copies)
    }

    @Test
    fun dealingWithDamageCanBeUndone() {
        val state = SharedPreferencesBackupState.of(context)
        state.addCopy(old) { it }
        state.onDamaged()
        val damage = checkNotNull(state.damage.value)
        state.onDealtWith()

        state.tellAgain(damage)

        assertEquals(DatabaseDamage(old), state.damage.value)
        assertEquals(DatabaseDamage(old), SharedPreferencesBackupState.of(context).damage.value)
    }

    @Test
    fun theLastBackupTimeIsRememberedAcrossInstances() {
        assertNull(SharedPreferencesBackupState.of(context).lastBackupAt)
        SharedPreferencesBackupState.of(context).lastBackupAt = Instant.parse("2026-03-05T14:02:03Z")

        assertEquals(Instant.parse("2026-03-05T14:02:03Z"), SharedPreferencesBackupState.of(context).lastBackupAt)
    }
}

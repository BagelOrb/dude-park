package com.bagelorb.dudepark.feature.account

import com.bagelorb.dudepark.core.backup.BackupCopy
import com.bagelorb.dudepark.core.backup.BackupKind
import com.bagelorb.dudepark.core.backup.DatabaseDamage
import com.bagelorb.dudepark.core.backup.DatabaseRestore
import com.bagelorb.dudepark.core.backup.RestoreResult
import com.bagelorb.dudepark.core.testing.FakeDatabaseDamageLog
import com.bagelorb.dudepark.core.testing.TestKind
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category

@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.ViewModel::class)
class DamageViewModelTest {
    private val damage = DatabaseDamage(listOf(BackupCopy("content://copy/1", Instant.EPOCH, 1_000, BackupKind.FULL)))
    private val log = FakeDatabaseDamageLog(damage)
    private val restored = mutableListOf<String>()
    private var answer = CompletableDeferred<RestoreResult>()

    /** As the real one: what was restored is dealt with. */
    private val restore = object : DatabaseRestore {
        override suspend fun restore(uri: String): RestoreResult {
            restored += uri
            return answer.await().also { if (it is RestoreResult.Restored) log.onDealtWith() }
        }
    }

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = DamageViewModel(log, restore)

    @Test
    fun theLastCopyIsRestoredOnceAndThenTheNoticeGoes() = runTest {
        val vm = viewModel()

        repeat(2) { vm.onRestoreClicked() }
        assertEquals(true, vm.uiState.value?.isRestoring)
        answer.complete(RestoreResult.Restored(3, 0, 0, 0))

        assertEquals(listOf("content://copy/1"), restored)
        assertNull(vm.uiState.value)
        assertEquals(DamageMessage.Restored(damage.lastCopy), vm.messages.first())
    }

    @Test
    fun aCopyThatCannotBeReadIsNotTriedAgainButAnotherIsAskedFor() {
        val vm = viewModel()
        assertEquals(false, vm.uiState.value?.asksForFile)

        vm.onRestoreClicked()
        answer.complete(RestoreResult.Unreadable)

        val state = checkNotNull(vm.uiState.value)
        assertTrue(state.asksForFile)
        assertFalse(state.isRestoring)
        answer = CompletableDeferred(RestoreResult.Restored(3, 0, 0, 0))
        vm.onFilesPicked(emptyList())
        vm.onFilesPicked(listOf("content://picked/1"))
        assertEquals(listOf("content://copy/1", "content://picked/1"), restored)
        assertNull(vm.uiState.value)
    }

    @Test
    fun aCopyThatCouldNotBeAddedCanBeTriedAgain() {
        val vm = viewModel()
        vm.onRestoreClicked()
        answer.complete(RestoreResult.Failed)

        assertEquals(DamageUiState(damage, failure = RestoreResult.Failed), vm.uiState.value)
        assertEquals(false, vm.uiState.value?.asksForFile)
    }

    @Test
    fun withoutAKnownCopyAFileIsAskedFor() {
        log.damage.value = DatabaseDamage(emptyList())

        assertEquals(true, viewModel().uiState.value?.asksForFile)
    }

    @Test
    fun dismissingCanBeUndone() = runTest {
        val vm = viewModel()

        vm.onDismiss()
        assertNull(vm.uiState.value)
        val message = vm.messages.first() as DamageMessage.Dismissed
        vm.onUndoDismiss(message.damage)

        assertEquals(DamageUiState(damage), vm.uiState.value)
    }

    private val full = BackupCopy("content://full", Instant.EPOCH, 1_000, BackupKind.FULL)
    private val small = BackupCopy("content://small", Instant.EPOCH.plusSeconds(60), 10, BackupKind.SMALL)

    /** A restore that answers by URI. */
    private fun viewModelWith(answers: Map<String, RestoreResult>): DamageViewModel {
        log.damage.value = DatabaseDamage(listOf(small, full))
        val restore = object : DatabaseRestore {
            override suspend fun restore(uri: String) = answers.getValue(uri).also {
                restored += uri
                if (it is RestoreResult.Restored) log.onRestored(uri)
            }
        }
        return DamageViewModel(log, restore)
    }

    @Test
    fun oneTapRestoresTheSmallAndTheFullCopy() = runTest {
        val vm = viewModelWith(mapOf(small.uri to RestoreResult.Restored(0, 0, 0, 0), full.uri to RestoreResult.Restored(3, 0, 0, 0)))

        vm.onRestoreClicked()

        assertEquals(listOf(small.uri, full.uri), restored)
        assertNull(vm.uiState.value)
        assertEquals(DamageMessage.Restored(small), vm.messages.first())
    }

    @Test
    fun whenOneOfThemCannotBeReadTheOtherIsRestoredAndTheNoticeStaysAboutTheFirst() {
        val vm = viewModelWith(mapOf(small.uri to RestoreResult.Unreadable, full.uri to RestoreResult.Restored(3, 0, 0, 0)))

        vm.onRestoreClicked()

        assertEquals(listOf(small.uri, full.uri), restored)
        assertEquals(DamageUiState(DatabaseDamage(listOf(small)), failure = RestoreResult.Unreadable, restored = full), vm.uiState.value)
    }
}

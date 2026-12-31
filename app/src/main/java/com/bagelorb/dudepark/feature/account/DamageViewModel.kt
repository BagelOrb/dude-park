package com.bagelorb.dudepark.feature.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bagelorb.dudepark.core.backup.BackupCopy
import com.bagelorb.dudepark.core.backup.DatabaseDamage
import com.bagelorb.dudepark.core.backup.DatabaseDamageLog
import com.bagelorb.dudepark.core.backup.DatabaseRestore
import com.bagelorb.dudepark.core.backup.RestoreResult
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What Home says about a [damage] of the database; null in [DamageViewModel.uiState] when there is none, or it was dealt with. */
data class DamageUiState(
    val damage: DatabaseDamage,
    val isRestoring: Boolean = false,
    /** Why the last restore changed nothing (never [RestoreResult.Restored]). */
    val failure: RestoreResult? = null,
    /** Whether [failure] is about a file the user picked, and not about the last copy. */
    val hasPickedFile: Boolean = false,
    /** What is back already, the newest of it, when another copy could not be restored; null while the app is still as it started. */
    val restored: BackupCopy? = null,
) {
    /** Whether the user has to say which file: there is no known copy, or it can't be used. */
    val asksForFile get() = damage.lastCopy == null || failure is RestoreResult.Unreadable || failure is RestoreResult.TooNew
}

/** What is said once, when the damage is no longer on Home. */
sealed interface DamageMessage {
    /** What was backed up until the time of [copy] is back, or a file that the user picked if null. */
    data class Restored(val copy: BackupCopy?) : DamageMessage

    /** The user dismissed [damage], which can be undone. */
    data class Dismissed(val damage: DatabaseDamage) : DamageMessage
}

/**
 * Restores a backup from Home after the database got damaged. Unlike *Restore from backup* in Data & storage it leaves the settings alone,
 * also those in the backup: they are in a file of their own, which wasn't damaged. The [restore] itself tells [log] that it was dealt with.
 */
class DamageViewModel(private val log: DatabaseDamageLog, private val restore: DatabaseRestore) : ViewModel() {
    private data class Attempt(
        val isRestoring: Boolean = false,
        val failure: RestoreResult? = null,
        val hasPickedFile: Boolean = false,
        val restored: BackupCopy? = null,
    )

    private val attempt = MutableStateFlow(Attempt())
    private val _messages = Channel<DamageMessage>(Channel.UNLIMITED)
    val messages: Flow<DamageMessage> = _messages.receiveAsFlow()

    val uiState: StateFlow<DamageUiState?> = combine(log.damage, attempt, ::stateOf)
        .stateIn(viewModelScope, SharingStarted.Eagerly, stateOf(log.damage.value, attempt.value))

    private fun stateOf(damage: DatabaseDamage?, attempt: Attempt) =
        damage?.let { DamageUiState(it, attempt.isRestoring, attempt.failure, attempt.hasPickedFile, attempt.restored) }

    /** Restores the last copies from before the damage. One that can't be used doesn't keep the others from being restored. */
    fun onRestoreClicked() {
        val copies = log.damage.value?.copies.orEmpty()
        restoreFrom(copies.map { it.uri }, copies)
    }

    /** The system file picker returned (empty: cancelled). */
    fun onFilesPicked(uris: List<String>) = restoreFrom(uris, copies = emptyList())

    /** The [copies] are those at [uris], in the same order; none for files the user picked. */
    private fun restoreFrom(uris: List<String>, copies: List<BackupCopy>) {
        if (uris.isEmpty() || attempt.value.isRestoring) return
        attempt.update { it.copy(isRestoring = true) }
        viewModelScope.launch {
            val results = uris.map { restore.restore(it) }
            val failure = results.firstOrNull { it !is RestoreResult.Restored }
            val back = copies.zip(results).firstOrNull { (_, result) -> result is RestoreResult.Restored }?.first
            attempt.update { Attempt(failure = failure, hasPickedFile = copies.isEmpty(), restored = back ?: it.restored) }
            if (failure == null) _messages.send(DamageMessage.Restored(back))
        }
    }

    fun onDismiss() {
        val damage = log.damage.value ?: return
        log.onDealtWith()
        _messages.trySend(DamageMessage.Dismissed(damage))
    }

    fun onUndoDismiss(damage: DatabaseDamage) = log.tellAgain(damage)
}

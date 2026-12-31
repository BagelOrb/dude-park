package com.bagelorb.dudepark.core.backup

import kotlinx.coroutines.flow.StateFlow

/**
 * The database was found damaged and set aside, so the app began an empty one; [copies] are the backup copies that are still to be
 * restored, newest first: the last one of each kind from before, for each time that it got damaged. Together they hold all that was
 * backed up.
 */
data class DatabaseDamage(val copies: List<BackupCopy>) {
    val lastCopy: BackupCopy? get() = copies.firstOrNull()
}

/** Remembers, also after a restart, that the database got damaged, until the user has dealt with it. */
interface DatabaseDamageLog {
    val damage: StateFlow<DatabaseDamage?>

    /**
     * Forgets the [BackupState.copies], so that none from before the damage is ever deleted. It is stored when this returns.
     * True when earlier damage wasn't dealt with yet.
     */
    fun onDamaged(): Boolean

    /**
     * The user restored the backup at [uri]. When that is one of the [DatabaseDamage.copies], the others are still to be restored; any
     * other file was the user's own choice.
     */
    fun onRestored(uri: String) {
        val others = damage.value?.copies.orEmpty().filter { it.uri != uri }
        if (others.size in 1..<damage.value?.copies.orEmpty().size) keepOnly(others) else onDealtWith()
    }

    /** Only [copies] are still to be restored. */
    fun keepOnly(copies: List<BackupCopy>)

    /** The user restored a backup, or doesn't want to. */
    fun onDealtWith()

    /** Takes back [onDealtWith] for [damage]. */
    fun tellAgain(damage: DatabaseDamage)
}

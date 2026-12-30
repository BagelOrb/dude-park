package com.bagelorb.dudepark.core.backup

import kotlinx.coroutines.flow.StateFlow

/** The database was found damaged and set aside, so the app began an empty one; [lastCopy] is the newest backup copy from before. */
data class DatabaseDamage(val lastCopy: BackupCopy?)

/** Remembers, also after a restart, that the database got damaged, until the user has dealt with it. */
interface DatabaseDamageLog {
    val damage: StateFlow<DatabaseDamage?>

    /**
     * Forgets the [BackupState.copies], so that none from before the damage is ever deleted. It is stored when this returns.
     * True when earlier damage wasn't dealt with yet.
     */
    fun onDamaged(): Boolean

    /** The user restored a backup, or doesn't want to. */
    fun onDealtWith()

    /** Takes back [onDealtWith] for [damage]. */
    fun tellAgain(damage: DatabaseDamage)
}

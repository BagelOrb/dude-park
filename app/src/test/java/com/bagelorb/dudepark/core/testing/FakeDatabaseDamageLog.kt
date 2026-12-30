package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.backup.BackupCopy
import com.bagelorb.dudepark.core.backup.DatabaseDamage
import com.bagelorb.dudepark.core.backup.DatabaseDamageLog
import kotlinx.coroutines.flow.MutableStateFlow

/** In-memory [DatabaseDamageLog]. */
class FakeDatabaseDamageLog(damage: DatabaseDamage?) : DatabaseDamageLog {
    override val damage = MutableStateFlow(damage)

    override fun onDamaged(): Boolean {
        val isOnTop = damage.value != null
        damage.value = damage.value ?: DatabaseDamage(emptyList())
        return isOnTop
    }

    override fun keepOnly(copies: List<BackupCopy>) {
        damage.value = DatabaseDamage(copies)
    }

    override fun onDealtWith() {
        damage.value = null
    }

    override fun tellAgain(damage: DatabaseDamage) {
        this.damage.value = damage
    }
}

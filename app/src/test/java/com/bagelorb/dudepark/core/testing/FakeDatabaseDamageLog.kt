package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.backup.DatabaseDamage
import com.bagelorb.dudepark.core.backup.DatabaseDamageLog
import kotlinx.coroutines.flow.MutableStateFlow

/** In-memory [DatabaseDamageLog]. */
class FakeDatabaseDamageLog(damage: DatabaseDamage?) : DatabaseDamageLog {
    override val damage = MutableStateFlow(damage)

    override fun onDamaged() {
        damage.value = damage.value ?: DatabaseDamage(null)
    }

    override fun onDealtWith() {
        damage.value = null
    }

    override fun tellAgain(damage: DatabaseDamage) {
        this.damage.value = damage
    }
}

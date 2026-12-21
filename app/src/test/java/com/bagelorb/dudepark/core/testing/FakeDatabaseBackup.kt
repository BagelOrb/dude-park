package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.backup.DatabaseBackup

/** Counts backups; fails the next ones while [failure] is set. */
class FakeDatabaseBackup : DatabaseBackup {
    var count = 0
        private set
    var failure: Exception? = null

    override suspend fun backUp() {
        count++
        failure?.let { throw it }
    }
}

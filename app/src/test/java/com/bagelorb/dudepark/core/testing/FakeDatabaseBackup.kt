package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.backup.BackupKind
import com.bagelorb.dudepark.core.backup.DatabaseBackup

/** Remembers which backups were made or tried; fails the next ones while [failure] is set, and writes none while not [isNews]. */
class FakeDatabaseBackup : DatabaseBackup {
    val kinds = mutableListOf<BackupKind>()
    val count get() = kinds.size
    var failure: Exception? = null
    var isNews = true

    override suspend fun backUp(kind: BackupKind): Boolean {
        kinds += kind
        failure?.let { throw it }
        return isNews
    }
}

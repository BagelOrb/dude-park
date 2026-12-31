package com.bagelorb.dudepark.core.testing

import android.content.Context
import com.bagelorb.dudepark.core.backup.BackupFileOpener
import com.bagelorb.dudepark.core.backup.BackupRestorer
import com.bagelorb.dudepark.core.backup.RestoredRowsStore
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import java.io.File
import java.time.Clock
import kotlinx.coroutines.Dispatchers

/** A [BackupRestorer] that merges on the calling thread, that tells [onRestored] of a successful one. */
fun testBackupRestorer(
    context: Context,
    live: DudeParkDatabase,
    opener: BackupFileOpener,
    cacheDir: File,
    log: (String, Throwable) -> Unit = { _, _ -> },
    restored: RestoredRowsStore = RestoredRowsStore(File(cacheDir.path + "-rows.txt")) { _, error -> throw AssertionError(error) },
    clock: Clock = Clock.systemUTC(),
    onRestored: (String) -> Unit = {},
) = BackupRestorer(context, live, opener, restored, cacheDir, clock, Dispatchers.Unconfined, log) { uri, _ -> onRestored(uri) }
